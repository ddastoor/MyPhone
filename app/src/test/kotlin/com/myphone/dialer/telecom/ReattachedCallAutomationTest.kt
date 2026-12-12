package com.myphone.dialer.telecom

import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.myphone.dialer.MyPhoneApplication
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * On-connect automation (here: "start muted" for a contact) runs when a call connects, not again when
 * Telecom re-attaches MyPhone to a call that's already connected (after Android Auto, a restart).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReattachedCallAutomationTest {

    private val number = "+919820011223"

    private fun details(id: String, state: Int, direction: Int = Call.Details.DIRECTION_OUTGOING): Call.Details {
        val details = Shadow.newInstanceOf(Call.Details::class.java)
        ReflectionHelpers.setField(details, "mTelecomCallId", id)
        ReflectionHelpers.setField(details, "mState", state)
        ReflectionHelpers.setField(details, "mHandle", Uri.fromParts("tel", number, null))
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mCallDirection", direction)
        ReflectionHelpers.setField(details, "mCreationTimeMillis", System.currentTimeMillis() - 60_000L)
        ReflectionHelpers.setField(details, "mConnectTimeMillis", if (state == Call.STATE_ACTIVE) System.currentTimeMillis() - 50_000L else 0L)
        ReflectionHelpers.setField(details, "mCallerNumberVerificationStatus", Connection.VERIFICATION_STATUS_NOT_VERIFIED)
        if (state == Call.STATE_DISCONNECTED) ReflectionHelpers.setField(details, "mDisconnectCause", DisconnectCause(DisconnectCause.LOCAL))
        return details
    }

    private fun telecomCall(service: PhoneInCallService, id: String, state: Int, actions: MutableList<String>): Call {
        val phone = ReflectionHelpers.getField<Any>(service, "mPhone")
        val adapterInterface = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val proxy = Proxy.newProxyInstance(adapterInterface.classLoader, arrayOf(adapterInterface)) { _, method, _ ->
            actions.add(method.name)
            null
        }
        val adapter = ReflectionHelpers.callConstructor(
            Class.forName("android.telecom.InCallAdapter"),
            ReflectionHelpers.ClassParameter.from(adapterInterface, proxy),
        )
        // The service's own Phone must use the same adapter, so mute requests are recorded too.
        ReflectionHelpers.setField(phone, "mInCallAdapter", adapter)
        val call = ReflectionHelpers.callConstructor(
            Call::class.java,
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.Phone"), phone),
            ReflectionHelpers.ClassParameter.from(String::class.java, id),
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.InCallAdapter"), adapter),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, state),
            ReflectionHelpers.ClassParameter.from(String::class.java, service.packageName),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 34),
        )
        ReflectionHelpers.setField(call, "mDetails", details(id, state))
        return call
    }

    private fun changeState(call: Call, id: String, state: Int) {
        ReflectionHelpers.setField(call, "mState", state)
        ReflectionHelpers.setField(call, "mDetails", details(id, state))
        ReflectionHelpers.getField<List<Any>>(call, "mCallbackRecords").toList().forEach { record ->
            ReflectionHelpers.getField<Call.Callback>(record, "mCallback").onStateChanged(call, state)
        }
    }

    private fun startMutedFor(number: String) {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        app.container.contactCallPrefsRepository.setNumberPref(
            rawNumber = number,
            startMuted = true,
            defaultCountryIso = app.container.settingsRepository.resolveDefaultCountryIso(),
        )
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun freshCall_isMutedWhenItConnects() {
        startMutedFor(number)
        val service = Robolectric.buildService(PhoneInCallService::class.java).create().get()
        val actions = mutableListOf<String>()
        val call = telecomCall(service, "tc-fresh", Call.STATE_DIALING, actions)
        try {
            service.onCallAdded(call)
            idle()
            changeState(call, "tc-fresh", Call.STATE_ACTIVE)
            idle()
            assertTrue("start-muted contact is muted on connect", "mute" in actions)
        } finally {
            changeState(call, "tc-fresh", Call.STATE_DISCONNECTED)
            service.onCallRemoved(call)
            idle()
        }
    }

    @Test
    fun reattachedConnectedCall_isNotMutedAgain() {
        startMutedFor(number)
        val service = Robolectric.buildService(PhoneInCallService::class.java).create().get()
        val actions = mutableListOf<String>()
        // The user unmuted earlier in the call; Telecom now hands MyPhone the live call again.
        val call = telecomCall(service, "tc-reattached", Call.STATE_ACTIVE, actions)
        try {
            service.onCallAdded(call)
            idle()
            changeState(call, "tc-reattached", Call.STATE_ACTIVE)
            idle()
            assertFalse("no automatic mute in the middle of a call", "mute" in actions)
        } finally {
            changeState(call, "tc-reattached", Call.STATE_DISCONNECTED)
            service.onCallRemoved(call)
            idle()
        }
    }
}
