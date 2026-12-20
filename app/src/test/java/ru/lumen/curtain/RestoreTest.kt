package ru.lumen.curtain

import org.junit.Assert.*
import org.junit.Test

class RestoreTest {
    @Test fun onlyConfirmedDeviceCanBeRemembered() {
        val curtain=Found("02:00:00:00:00:01","Curtain",-50,"",Advert(194,30,6))
        val online=Link(selected=curtain,connected=true,ready=true,lamp=LampState(194,6,true,0x74,1,50,900))
        assertEquals(curtain,online.confirmed)
        assertNull(online.copy(connected=false).confirmed)
        assertNull(online.copy(ready=false).confirmed)
        assertNull(online.copy(lamp=null).confirmed)
        assertNull(online.copy(lamp=online.lamp!!.copy(product=195)).confirmed)
        assertNull(online.copy(selected=curtain.copy(ad=Advert(195,1,1))).confirmed)
    }
    @Test fun retriesStopInBackgroundOrAfterThreeAttempts() {
        val policy=RestorePolicy(true)
        assertNull(policy.nextDelay())
        policy.visibility(true)
        assertEquals(listOf(400L,3000L,9000L,null),List(4) { policy.nextDelay() })
        policy.visibility(false)
        assertNull(policy.nextDelay())
        policy.visibility(true)
        assertEquals(400L,policy.nextDelay())
        policy.confirmed()
        assertEquals(400L,policy.nextDelay())
    }
    @Test fun explicitDisconnectRequiresAnotherSuccessfulConnection() {
        val policy=RestorePolicy(false)
        policy.visibility(true)
        assertNull(policy.nextDelay())
        policy.confirmed()
        assertEquals(400L,policy.nextDelay())
        policy.pause()
        policy.visibility(false)
        policy.visibility(true)
        assertNull(policy.nextDelay())
    }
    @Test fun maxPlaybackPreservesBrightness() {
        assertEquals("e20901641400",C2.play(100,20).hex())
        assertThrows(IllegalArgumentException::class.java) { C2.play(101,20) }
    }
}
