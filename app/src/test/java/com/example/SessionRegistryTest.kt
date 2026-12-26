package com.example

import com.example.server.SessionRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRegistryTest {

    @Test
    fun loopbackIpsAreExcludedFromDevicesListAndCount() {
        val registry = SessionRegistry()
        assertFalse(registry.registerPassiveBrowser("127.0.0.1", "Mozilla/5.0 Android Chrome"))
        assertFalse(registry.registerPassiveBrowser("::1", "Mozilla/5.0 Android Chrome"))
        assertFalse(registry.registerPassiveBrowser("localhost", "Mozilla/5.0 Linux Chrome"))
        assertFalse(registry.recordTransfer("127.0.0.1", 1024L, "Chrome"))
        assertFalse(registry.onRealtimeClientConnected("127.0.0.1", "Chrome"))

        val (session, err) = registry.pairDevice(
            providedPin = "123456",
            expectedPin = "123456",
            pinRequired = true,
            clientIp = "127.0.0.1",
            userAgent = "Mozilla/5.0 Android Chrome",
            customName = null,
            expireMinutes = 60,
        )
        assertNull(err)
        assertNotNull(session)
        assertTrue(registry.devices.value.isEmpty())
        assertEquals(0, registry.activeDeviceCount())
    }

    @Test
    fun pairedCustomNamePreservedAcrossPassiveReloadsAndDisplayNameLookup() {
        val registry = SessionRegistry()
        val (session, err) = registry.pairDevice(
            providedPin = "482910",
            expectedPin = "482910",
            pinRequired = true,
            clientIp = "192.168.1.42",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X) Chrome/120.0",
            customName = "Work Laptop",
            expireMinutes = 60,
        )
        assertNull(err)
        assertNotNull(session)

        registry.registerPassiveBrowser("192.168.1.42", "Mozilla/5.0 (Macintosh) Safari/17.0")
        val device = registry.devices.value.single()
        assertEquals("Work Laptop", device.name)
        assertTrue(device.isPaired)
        assertEquals("Work Laptop", registry.getDisplayName("192.168.1.42", "Other Browser"))
    }

    @Test
    fun revokedDeviceIsNotOverwrittenOrCountedActive() {
        val registry = SessionRegistry()
        val (session, _) = registry.pairDevice(
            providedPin = "482910",
            expectedPin = "482910",
            pinRequired = true,
            clientIp = "192.168.1.50",
            userAgent = "Mozilla/5.0 (iPhone) Safari/17.0",
            customName = "Alex iPhone",
            expireMinutes = 60,
        )
        assertNotNull(session)
        val deviceId = registry.devices.value.single().id
        assertTrue(registry.recordTransfer("192.168.1.50", 2048L))
        assertTrue(registry.onRealtimeClientConnected("192.168.1.50", "iPhone"))

        val revokedIp = registry.revokeDevice(deviceId)
        assertEquals("192.168.1.50", revokedIp)
        assertEquals(0, registry.activeDeviceCount())
        assertNull(registry.validateToken(session!!.token, "192.168.1.50"))

        assertFalse(registry.registerPassiveBrowser("192.168.1.50", "Mozilla/5.0 (Windows NT 10.0) Chrome/120"))
        assertFalse(registry.recordTransfer("192.168.1.50", 4096L))

        val after = registry.devices.value.single()
        assertEquals("Alex iPhone", after.name)
        assertTrue(after.isRevoked)
        assertFalse(after.isPaired)
        assertEquals(0, after.activeConnectionCount)
        assertEquals(1, after.transferCount)
        assertEquals(2048L, after.bytesTransferred)
    }

    @Test
    fun directTransferAutoRegistersDeviceWhenPinDisabled() {
        val registry = SessionRegistry()
        assertTrue(
            registry.recordTransfer(
                clientIp = "192.168.1.77",
                bytes = 5120L,
                userAgent = "Mozilla/5.0 (Windows NT 10.0) Chrome/120.0",
            ),
        )
        assertTrue(registry.recordTransfer("192.168.1.77", 1024L))

        val device = registry.devices.value.single()
        assertEquals("192.168.1.77", device.ipAddress)
        assertEquals("Windows PC · Chrome", device.name)
        assertEquals(2, device.transferCount)
        assertEquals(6144L, device.bytesTransferred)
        assertFalse(device.isPaired)
        assertEquals(1, registry.activeDeviceCount())
    }

    @Test
    fun realtimeConnectionCountKeepsDeviceActiveAcrossMultipleTabs() {
        val registry = SessionRegistry()
        assertTrue(registry.onRealtimeClientConnected("192.168.1.88", "Mozilla/5.0 (iPad) Safari/17.0"))
        assertTrue(registry.onRealtimeClientConnected("192.168.1.88", "Mozilla/5.0 (iPad) Safari/17.0"))
        assertEquals(2, registry.devices.value.single().activeConnectionCount)

        assertTrue(registry.onRealtimeClientDisconnected("192.168.1.88"))
        val mid = registry.devices.value.single()
        assertEquals(1, mid.activeConnectionCount)
        // Still active well after timeout because a live socket remains open
        assertTrue(SessionRegistry.isDeviceActive(mid, mid.lastActivityAt + SessionRegistry.ACTIVE_TIMEOUT_MS + 60_000L))

        assertTrue(registry.onRealtimeClientDisconnected("192.168.1.88"))
        val closed = registry.devices.value.single()
        assertEquals(0, closed.activeConnectionCount)
        // Idle after timeout once no sockets remain open
        assertFalse(SessionRegistry.isDeviceActive(closed, closed.lastActivityAt + SessionRegistry.ACTIVE_TIMEOUT_MS + 1_000L))
    }

    @Test
    fun invalidateAllSessionsUnpairsAndResetClearsAllDevices() {
        val registry = SessionRegistry()
        val (session, _) = registry.pairDevice(
            providedPin = "111111",
            expectedPin = "111111",
            pinRequired = true,
            clientIp = "192.168.1.90",
            userAgent = "Mozilla/5.0 (Linux) Firefox/121.0",
            customName = "Desk Linux",
            expireMinutes = 60,
        )
        assertNotNull(session)
        assertTrue(registry.devices.value.single().isPaired)

        registry.invalidateAllSessions()
        assertNull(registry.validateToken(session!!.token, "192.168.1.90"))
        assertFalse(registry.devices.value.single().isPaired)

        registry.reset()
        assertTrue(registry.devices.value.isEmpty())
        assertEquals(0, registry.activeDeviceCount())
    }
}
