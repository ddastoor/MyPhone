package com.myphone.dialer.telecom

import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy
import java.time.Duration

/** A flash call rings for [FlashCallController.RING_MILLIS] from when it dials, not from the SIM picker. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlashCallSimPickerTest {

    private fun details(state: Int, number: String): Call.Details {
        val details = Shadow.newInstanceOf(Call.Details::class.java)
        ReflectionHelpers.setField(details, "mTelecomCallId", "tc-flash-1")
        ReflectionHelpers.setField(details, "mState", state)
        ReflectionHelpers.setField(details, "mHandle", Uri.fromParts("tel", number, null))
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mCallDirection", Call.Details.DIRECTION_OUTGOING)
        ReflectionHelpers.setField(details, "mCreationTimeMillis", System.currentTimeMillis())
        ReflectionHelpers.setField(details, "mCallerNumberVerificationStatus", Connection.VERIFICATION_STATUS_NOT_VERIFIED)
        return details
    }

    private fun telecomCall(service: PhoneInCallService, state: Int, details: Call.Details, actions: MutableList<String>): Call {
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
        val call = ReflectionHelpers.callConstructor(
            Call::class.java,
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.Phone"), phone),
            ReflectionHelpers.ClassParameter.from(String::class.java, "tc-flash-1"),
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.InCallAdapter"), adapter),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, state),
            ReflectionHelpers.ClassParameter.from(String::class.java, service.packageName),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 34),
        )
        ReflectionHelpers.setField(call, "mDetails", details)
        return call
    }

    private fun changeState(call: Call, state: Int, details: Call.Details) {
        ReflectionHelpers.setField(call, "mState", state)
        ReflectionHelpers.setField(call, "mDetails", details)
        ReflectionHelpers.getField<List<Any>>(call, "mCallbackRecords").toList().forEach { record ->
            ReflectionHelpers.getField<Call.Callback>(record, "mCallback").onStateChanged(call, state)
        }
    }

    private fun idle(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun timeInTheSimPicker_doesNotCount() {
        val number = "+919820011223"
        val service = Robolectric.buildService(PhoneInCallService::class.java).create().get()
        val actions = mutableListOf<String>()
        FlashCallController.markNext(number, "IN")
        val call = telecomCall(service, Call.STATE_SELECT_PHONE_ACCOUNT, details(Call.STATE_SELECT_PHONE_ACCOUNT, number), actions)
        try {
            service.onCallAdded(call)
            // Twenty seconds choosing a SIM: the call must not be hung up meanwhile.
            idle(20)
            assertFalse("hung up while choosing a SIM", "disconnectCall" in actions)

            changeState(call, Call.STATE_DIALING, details(Call.STATE_DIALING, number))
            idle(FlashCallController.RING_MILLIS / 1000 - 2)
            assertFalse("hung up before ringing long enough", "disconnectCall" in actions)
            idle(3)
            assertTrue("flash call ends by itself after dialling", "disconnectCall" in actions)
        } finally {
            changeState(call, Call.STATE_DISCONNECTED, details(Call.STATE_DISCONNECTED, number))
            service.onCallRemoved(call)
            idle(1)
        }
    }
}
