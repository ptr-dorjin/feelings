package feelings.guide

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication
import feelings.guide.reminder.ReminderRescheduleReceiver

class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)

    /**
     * The system can deliver a broadcast to [ReminderRescheduleReceiver] while no test is running:
     * MY_PACKAGE_REPLACED right after the APK is installed, BOOT_COMPLETED, or TIME_SET when an
     * emulator syncs its clock. Hilt's test component only exists during a test, so the receiver
     * throws, which would crash the whole run. There's nothing to reschedule then, so that one
     * failure is ignored; returning true makes the system finish the broadcast normally. Anything
     * else the receiver throws, including during a test, is still reported.
     */
    override fun onException(obj: Any?, e: Throwable): Boolean {
        if (obj is ReminderRescheduleReceiver && e.isMissingHiltTestComponent()) {
            Log.w("HiltTestRunner", "Ignoring a system broadcast received outside a test", e)
            return true
        }
        return super.onException(obj, e)
    }

    private fun Throwable.isMissingHiltTestComponent() =
        this is IllegalStateException &&
            message?.startsWith("The component was not created. Check that you have added the HiltAndroidRule") == true
}
