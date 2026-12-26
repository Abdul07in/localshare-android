package com.example.server

import com.example.data.model.ConnectedDevice
import com.example.data.security.RateLimiter
import com.example.data.security.SecurityUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class AuthSession(
    val token: String,
    val deviceId: String,
    val deviceName: String,
    val ipAddress: String,
    val createdAt: Long,
    val expiresAt: Long,
)

class SessionRegistry {
    private val sessions = ConcurrentHashMap<String, AuthSession>()
    private val devicesMap = ConcurrentHashMap<String, ConnectedDevice>()
    private val revokedIps = ConcurrentHashMap<String, Long>()
    private val realtimeConnectionCounts = ConcurrentHashMap<String, Int>()
    private val pairRateLimiter = RateLimiter(maxRequests = 8, windowMillis = 60_000L)
    val uploadRateLimiter = RateLimiter(maxRequests = 60, windowMillis = 60_000L)

    private val _devices = MutableStateFlow<List<ConnectedDevice>>(emptyList())
    val devices: StateFlow<List<ConnectedDevice>> = _devices.asStateFlow()

    @Volatile
    private var lastActivityTimestamp: Long = System.currentTimeMillis()

    fun getLastActivity(): Long = lastActivityTimestamp

    fun touchGlobalActivity() {
        lastActivityTimestamp = System.currentTimeMillis()
    }

    fun isIpRevoked(ip: String): Boolean = !isLoopbackIp(ip) && revokedIps.containsKey(ip)

    fun allowPairAttempt(ip: String): Boolean = pairRateLimiter.allow(ip)

    fun getDisplayName(clientIp: String, userAgent: String): String {
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp }
        if (existing != null && existing.name.isNotBlank()) return existing.name
        if (isLoopbackIp(clientIp)) return "This device (Preview)"
        return SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp)
    }

    fun pairDevice(
        providedPin: String,
        expectedPin: String,
        pinRequired: Boolean,
        clientIp: String,
        userAgent: String,
        customName: String?,
        expireMinutes: Int,
    ): Pair<AuthSession?, String?> {
        if (isIpRevoked(clientIp)) {
            return null to "Access revoked from this device."
        }
        if (pinRequired) {
            if (!pairRateLimiter.allow(clientIp)) {
                return null to "Too many attempts. Please wait a minute and try again."
            }
            if (!SecurityUtils.constantTimeEquals(expectedPin, providedPin.trim())) {
                return null to "Incorrect session PIN."
            }
        }

        val now = System.currentTimeMillis()
        val trimmedCustom = customName?.trim()?.take(48)?.takeIf { it.isNotEmpty() }
        val isLoopback = isLoopbackIp(clientIp)

        val deviceId: String
        val deviceName: String

        if (isLoopback) {
            deviceId = "loopback-preview"
            deviceName = trimmedCustom ?: "This device (Preview)"
        } else {
            val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp && !it.isRevoked }
            deviceName = trimmedCustom
                ?: existing?.takeIf { it.isPaired && it.name.isNotBlank() }?.name
                ?: SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp)

            val device = if (existing != null) {
                existing.copy(
                    name = deviceName,
                    lastActivityAt = now,
                    userAgent = userAgent.take(160).ifEmpty { existing.userAgent },
                    isPaired = true,
                    activeConnectionCount = realtimeConnectionCounts[clientIp] ?: existing.activeConnectionCount,
                )
            } else {
                ConnectedDevice(
                    id = UUID.randomUUID().toString(),
                    name = deviceName,
                    ipAddress = clientIp,
                    userAgent = userAgent.take(160),
                    connectedAt = now,
                    lastActivityAt = now,
                    isPaired = true,
                    activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
                )
            }
            deviceId = device.id
            devicesMap[device.id] = device
            publishDevices()
        }

        val token = SecurityUtils.generateSessionToken()
        val session = AuthSession(
            token = token,
            deviceId = deviceId,
            deviceName = deviceName,
            ipAddress = clientIp,
            createdAt = now,
            expiresAt = now + expireMinutes.toLong() * 60_000L,
        )
        sessions[token] = session
        touchGlobalActivity()
        return session to null
    }

    /**
     * Records a passive browser page load (`GET /`).
     * Excludes loopback requests, preserves revoked records and paired names,
     * and returns true when the visible device list meaningfully changed.
     */
    fun registerPassiveBrowser(clientIp: String, userAgent: String): Boolean {
        if (clientIp.isBlank() || clientIp == "unknown" || isLoopbackIp(clientIp)) {
            return false
        }
        val now = System.currentTimeMillis()
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp }
        if (existing != null) {
            if (existing.isRevoked) {
                return false
            }
            val wasIdle = !isDeviceActive(existing, now)
            val updated = existing.copy(
                lastActivityAt = now,
                userAgent = existing.userAgent.ifEmpty { userAgent.take(160) },
                activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
            )
            devicesMap[existing.id] = updated
            if (wasIdle || (now - existing.lastActivityAt) >= ACTIVITY_PUBLISH_THROTTLE_MS) {
                publishDevices()
            }
            touchGlobalActivity()
            return wasIdle
        }
        val device = ConnectedDevice(
            id = UUID.randomUUID().toString(),
            name = SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp),
            ipAddress = clientIp,
            userAgent = userAgent.take(160),
            connectedAt = now,
            lastActivityAt = now,
            isPaired = false,
            activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
        )
        devicesMap[device.id] = device
        publishDevices()
        touchGlobalActivity()
        return true
    }

    fun onRealtimeClientConnected(clientIp: String, userAgent: String): Boolean {
        if (clientIp.isBlank() || clientIp == "unknown" || isLoopbackIp(clientIp) || isIpRevoked(clientIp)) {
            return false
        }
        val newCount = realtimeConnectionCounts.compute(clientIp) { _, count -> (count ?: 0) + 1 } ?: 1
        val now = System.currentTimeMillis()
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp }
        if (existing != null && existing.isRevoked) {
            realtimeConnectionCounts.remove(clientIp)
            return false
        }
        val device = existing?.copy(
            lastActivityAt = now,
            userAgent = existing.userAgent.ifEmpty { userAgent.take(160) },
            activeConnectionCount = newCount,
        ) ?: ConnectedDevice(
            id = UUID.randomUUID().toString(),
            name = SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp),
            ipAddress = clientIp,
            userAgent = userAgent.take(160),
            connectedAt = now,
            lastActivityAt = now,
            isPaired = false,
            activeConnectionCount = newCount,
        )
        devicesMap[device.id] = device
        publishDevices()
        touchGlobalActivity()
        return true
    }

    fun onRealtimeClientDisconnected(clientIp: String): Boolean {
        if (clientIp.isBlank() || clientIp == "unknown" || isLoopbackIp(clientIp)) {
            return false
        }
        val newCount = realtimeConnectionCounts.compute(clientIp) { _, count ->
            val next = (count ?: 1) - 1
            if (next <= 0) null else next
        } ?: 0
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp } ?: return false
        devicesMap[existing.id] = existing.copy(
            lastActivityAt = System.currentTimeMillis(),
            activeConnectionCount = newCount,
        )
        publishDevices()
        return true
    }

    fun touchDevice(clientIp: String, userAgent: String): Boolean {
        if (clientIp.isBlank() || clientIp == "unknown" || isLoopbackIp(clientIp) || isIpRevoked(clientIp)) {
            return false
        }
        val now = System.currentTimeMillis()
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp }
        if (existing != null) {
            if (existing.isRevoked) return false
            val wasIdle = !isDeviceActive(existing, now)
            devicesMap[existing.id] = existing.copy(
                lastActivityAt = now,
                userAgent = existing.userAgent.ifEmpty { userAgent.take(160) },
                activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
            )
            if (wasIdle || (now - existing.lastActivityAt) >= ACTIVITY_PUBLISH_THROTTLE_MS) {
                publishDevices()
            }
            touchGlobalActivity()
            return wasIdle
        }
        val device = ConnectedDevice(
            id = UUID.randomUUID().toString(),
            name = SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp),
            ipAddress = clientIp,
            userAgent = userAgent.take(160),
            connectedAt = now,
            lastActivityAt = now,
            isPaired = false,
            activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
        )
        devicesMap[device.id] = device
        publishDevices()
        touchGlobalActivity()
        return true
    }

    fun validateToken(token: String?, clientIp: String): AuthSession? {
        if (token.isNullOrBlank() || isIpRevoked(clientIp)) return null
        val session = sessions[token] ?: return null
        val now = System.currentTimeMillis()
        if (now > session.expiresAt) {
            sessions.remove(token)
            return null
        }
        if (session.ipAddress != clientIp) {
            return null
        }
        if (!isLoopbackIp(clientIp)) {
            devicesMap[session.deviceId]?.let { device ->
                if (device.isRevoked) {
                    sessions.remove(token)
                    return null
                }
                val wasIdle = !isDeviceActive(device, now)
                devicesMap[device.id] = device.copy(
                    lastActivityAt = now,
                    activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
                )
                if (wasIdle || (now - device.lastActivityAt) >= ACTIVITY_PUBLISH_THROTTLE_MS) {
                    publishDevices()
                }
            }
        }
        touchGlobalActivity()
        return session
    }

    /**
     * Records completed transfer bytes for a peer IP. Automatically creates a device
     * entry when PIN is disabled and a client hits upload/download directly.
     */
    fun recordTransfer(clientIp: String, bytes: Long, userAgent: String = ""): Boolean {
        if (clientIp.isBlank() || clientIp == "unknown" || isLoopbackIp(clientIp) || isIpRevoked(clientIp)) {
            return false
        }
        val now = System.currentTimeMillis()
        val safeBytes = bytes.coerceAtLeast(0L)
        val existing = devicesMap.values.firstOrNull { it.ipAddress == clientIp }
        if (existing != null && existing.isRevoked) {
            return false
        }
        val updated = if (existing != null) {
            existing.copy(
                lastActivityAt = now,
                userAgent = existing.userAgent.ifEmpty { userAgent.take(160) },
                transferCount = existing.transferCount + 1,
                bytesTransferred = existing.bytesTransferred + safeBytes,
                activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
            )
        } else {
            ConnectedDevice(
                id = UUID.randomUUID().toString(),
                name = SecurityUtils.parseFriendlyDeviceName(userAgent, clientIp),
                ipAddress = clientIp,
                userAgent = userAgent.take(160),
                connectedAt = now,
                lastActivityAt = now,
                transferCount = 1,
                bytesTransferred = safeBytes,
                isPaired = false,
                activeConnectionCount = realtimeConnectionCounts[clientIp] ?: 0,
            )
        }
        devicesMap[updated.id] = updated
        publishDevices()
        touchGlobalActivity()
        return true
    }

    fun revokeDevice(deviceId: String): String? {
        val device = devicesMap[deviceId] ?: return null
        devicesMap[deviceId] = device.copy(
            isRevoked = true,
            isPaired = false,
            activeConnectionCount = 0,
        )
        revokedIps[device.ipAddress] = System.currentTimeMillis()
        realtimeConnectionCounts.remove(device.ipAddress)
        sessions.entries.removeIf { it.value.deviceId == deviceId || it.value.ipAddress == device.ipAddress }
        publishDevices()
        return device.ipAddress
    }

    fun restoreDevice(deviceId: String) {
        val device = devicesMap[deviceId] ?: return
        devicesMap[deviceId] = device.copy(isRevoked = false)
        revokedIps.remove(device.ipAddress)
        publishDevices()
    }

    fun invalidateAllSessions() {
        sessions.clear()
        pairRateLimiter.clear()
        uploadRateLimiter.clear()
        val now = System.currentTimeMillis()
        devicesMap.replaceAll { _, device ->
            if (device.isPaired) device.copy(isPaired = false, lastActivityAt = minOf(device.lastActivityAt, now))
            else device
        }
        publishDevices()
    }

    fun reset() {
        sessions.clear()
        devicesMap.clear()
        revokedIps.clear()
        realtimeConnectionCounts.clear()
        pairRateLimiter.clear()
        uploadRateLimiter.clear()
        publishDevices()
    }

    fun activeDeviceCount(nowMs: Long = System.currentTimeMillis()): Int =
        devicesMap.values.count { isDeviceActive(it, nowMs) }

    private fun publishDevices() {
        _devices.value = devicesMap.values
            .filterNot { isLoopbackIp(it.ipAddress) }
            .sortedWith(
                compareBy<ConnectedDevice> { it.isRevoked }
                    .thenByDescending { isDeviceActive(it) }
                    .thenByDescending { it.lastActivityAt },
            )
    }

    companion object {
        const val ACTIVE_TIMEOUT_MS = 2 * 60_000L
        private const val ACTIVITY_PUBLISH_THROTTLE_MS = 3_000L

        fun isLoopbackIp(ip: String): Boolean {
            val normalized = ip.trim().lowercase(Locale.ROOT)
            return normalized == "127.0.0.1" ||
                normalized == "::1" ||
                normalized == "0:0:0:0:0:0:0:1" ||
                normalized == "localhost"
        }

        fun isDeviceActive(device: ConnectedDevice, nowMs: Long = System.currentTimeMillis()): Boolean {
            if (device.isRevoked) return false
            if (isLoopbackIp(device.ipAddress)) return false
            if (device.activeConnectionCount > 0) return true
            return (nowMs - device.lastActivityAt) <= ACTIVE_TIMEOUT_MS
        }
    }
}
