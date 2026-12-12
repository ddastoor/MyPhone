package com.myphone.dialer.telecom

import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.telecom.PrivateDialSessionTracker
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
 * Telecom unbinds MyPhone mid-call (Android Auto taking over, a restart) and hands the same call back
 * as a new Call object. A "dial privately" call must still stay out of Recents.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallRebindKeepsMarksTest {

    private val number = "+919820055555"
    private val createdAt = System.currentTimeMillis() - 30_000L

    private fun details(state: Int): Call.Details {
        val details = Shadow.newInstanceOf(Call.Details::class.java)
        ReflectionHelpers.setField(details, "mTelecomCallId", "tc-private")
        ReflectionHelpers.setField(details, "mState", state)
        ReflectionHelpers.setField(details, "mHandle", Uri.fromParts("tel", number, null))
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mCallDirection", Call.Details.DIRECTION_OUTGOING)
        ReflectionHelpers.setField(details, "mCreationTimeMillis", createdAt)
        ReflectionHelpers.setField(details, "mConnectTimeMillis", if (state == Call.STATE_DIALING) 0L else createdAt + 5_000L)
        ReflectionHelpers.setField(details, "mCallerNumberVerificationStatus", Connection.VERIFICATION_STATUS_NOT_VERIFIED)
        if (state == Call.STATE_DISCONNECTED) ReflectionHelpers.setField(details, "mDisconnectCause", DisconnectCause(DisconnectCause.LOCAL))
        return details
    }

    private fun telecomCall(service: PhoneInCallService, state: Int): Call {
        val phone = ReflectionHelpers.getField<Any>(service, "mPhone")
        val adapterInterface = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val proxy = Proxy.newProxyInstance(adapterInterface.classLoader, arrayOf(adapterInterface)) { _, _, _ -> null }
        val adapter = ReflectionHelpers.callConstructor(
            Class.forName("android.telecom.InCallAdapter"),
            ReflectionHelpers.ClassParameter.from(adapterInterface, proxy),
        )
        val call = ReflectionHelpers.callConstructor(
            Call::class.java,
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.Phone"), phone),
            ReflectionHelpers.ClassParameter.from(String::class.java, "tc-private"),
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.InCallAdapter"), adapter),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, state),
            ReflectionHelpers.ClassParameter.from(String::class.java, service.packageName),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 34),
        )
        ReflectionHelpers.setField(call, "mDetails", details(state))
        return call
    }

    private fun changeState(call: Call, state: Int) {
        ReflectionHelpers.setField(call, "mState", state)
        ReflectionHelpers.setField(call, "mDetails", details(state))
        ReflectionHelpers.getField<List<Any>>(call, "mCallbackRecords").toList().forEach { record ->
            ReflectionHelpers.getField<Call.Callback>(record, "mCallback").onStateChanged(call, state)
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun inRecents(app: MyPhoneApplication): Boolean {
        app.container.callLogRepository.refresh()
        return app.container.callLogRepository.callLogsFlow.value.any { it.number.filter(Char::isDigit).endsWith("9820055555") }
    }

    private fun placeCallHandedBackMidCall(markPrivate: Boolean): Boolean {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        app.container.callLogRepository.clearAll()
        if (markPrivate) PrivateDialSessionTracker.markNextCallPrivate(number, "IN")
        val service = Robolectric.buildService(PhoneInCallService::class.java).create().get()

        val first = telecomCall(service, Call.STATE_DIALING)
        service.onCallAdded(first)
        changeState(first, Call.STATE_ACTIVE)
        idle()

        // Android Auto takes the call: Telecom unbinds MyPhone, which sees the live call "removed".
        CallManager.onServiceUnbinding()
        service.onCallRemoved(first)
        idle()
        // ...and hands it back as a new Call object.
        CallManager.attachService(service)
        val handedBack = telecomCall(service, Call.STATE_ACTIVE)
        service.onCallAdded(handedBack)
        idle()

        changeState(handedBack, Call.STATE_DISCONNECTED)
        service.onCallRemoved(handedBack)
        idle()
        return inRecents(app)
    }

    @Test
    fun privateCall_staysOutOfRecents_afterBeingHandedBack() {
        assertFalse("a 'dial privately' call is never logged", placeCallHandedBackMidCall(markPrivate = true))
    }

    @Test
    fun ordinaryCall_isLoggedOnce_afterBeingHandedBack() {
        assertTrue(placeCallHandedBackMidCall(markPrivate = false))
    }
}
