package mx.atoledo.musica.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HfpCallsTest {
    // Mismo formato que BluetoothHeadsetClientCall.toString() de Android
    private fun call(state: String, id: Int = 1, device: Int = 123) =
        "BluetoothHeadsetClientCall{mDevice: $device, mId: $id, mUUID: 00000000-0000-0000-0000-000000000000, " +
            "mState: $state, mNumber: -45, mMultiParty: false, mOutgoing: false, mInBandRing: false}"

    @Test
    fun sigueUnaLlamadaDeEntranteATerminada() {
        val calls = HfpCalls()
        assertEquals("INCOMING", calls.update(call("INCOMING")))
        assertTrue(calls.active)
        calls.update(call("ACTIVE"))
        assertTrue(calls.active)
        calls.update(call("TERMINATED"))
        assertFalse(calls.active)
    }

    @Test
    fun conDosLlamadasSigueHastaQueTerminanLasDos() {
        val calls = HfpCalls()
        calls.update(call("ACTIVE", id = 1))
        calls.update(call("WAITING", id = 2))
        calls.update(call("TERMINATED", id = 1))
        assertTrue(calls.active)
        calls.update(call("TERMINATED", id = 2))
        assertFalse(calls.active)
    }

    @Test
    fun olvidaSoloElTelefonoQueSeDesconecta() {
        val calls = HfpCalls()
        calls.update(call("ACTIVE", device = -77))
        assertFalse(calls.forget("123"))
        assertTrue(calls.active)
        assertTrue(calls.forget("-77"))
        assertFalse(calls.active)
    }

    @Test
    fun ignoraUnTextoQueNoEsUnaLlamada() {
        val calls = HfpCalls()
        assertNull(calls.update("android.os.Bundle@1234"))
        assertFalse(calls.active)
    }
}
