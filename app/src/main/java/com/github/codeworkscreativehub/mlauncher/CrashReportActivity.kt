package com.github.codeworkscreativehub.mlauncher

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.github.codeworkscreativehub.common.CrashHandler
import com.github.codeworkscreativehub.common.getLocalizedString
import com.github.codeworkscreativehub.mlauncher.data.Constants
import com.github.codeworkscreativehub.mlauncher.helper.emptyString
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class CrashReportActivity : AppCompatActivity() {
    private var pkgName: String = emptyString()
    private var pkgVersion: String = emptyString()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pkgName = getLocalizedString(R.string.app_name)
        pkgVersion = this.packageManager.getPackageInfo(
            this.packageName,
            0
        ).versionName.toString()


        // Check for internet connection before sending crash report
        if (isInternetAvailable()) {
            // Show a dialog to ask if the user wants to report the crash
            MaterialAlertDialogBuilder(this)
                .setTitle(getLocalizedString(R.string.acra_crash))
                .setMessage(getLocalizedString(R.string.acra_dialog_text).format(pkgName))
                .setPositiveButton(getLocalizedString(R.string.acra_send_report)) { _, _ ->
                    openCrashIssue()
                }
                .setNegativeButton(getLocalizedString(R.string.acra_dont_send)) { _, _ ->
                    restartApp()
                }
                .setCancelable(false)
                .show()
        } else {
            finish()
        }
    }

    // Function to check internet connectivity
    private fun isInternetAvailable(): Boolean {
        val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Opens a filled in issue form in the browser. Nothing is sent until the user submits it there. */
    private fun openCrashIssue() {
        val report = readCrashFile()
        val stackTrace = report.substringAfter(CrashHandler.STACK_TRACE_HEADER, intent.getStringExtra("exception").orEmpty())
        val uri = "${Constants.URL_PROJECT}/issues/new".toUri().buildUpon()
            .appendQueryParameter("template", "04_CRASH_REPORT.yml")
            .appendQueryParameter("title", "[Crash Report] ${intent.getStringExtra("exception").orEmpty().take(MAX_TITLE_LENGTH)}")
            .appendQueryParameter("app-version", if (BuildConfig.LITE) "$pkgVersion lite" else pkgVersion)
            .appendQueryParameter("device-os-info", "Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
            .appendQueryParameter("logs", stackTrace.trim().take(MAX_LOG_LENGTH))
            .build()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            finish()
        } catch (_: ActivityNotFoundException) {
            restartApp()
        }
    }

    private fun readCrashFile(): String = try {
        intent.getStringExtra("crash_log_uri")?.toUri()
            ?.let { contentResolver.openInputStream(it) }
            ?.bufferedReader()?.use { it.readText() }
            .orEmpty()
    } catch (e: Exception) {
        e.printStackTrace()
        ""
    }

    private fun restartApp() {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        finish()
    }

    private companion object {
        const val MAX_TITLE_LENGTH = 100

        /** GitHub rejects addresses over about 8000 characters, and encoding makes the text longer. */
        const val MAX_LOG_LENGTH = 3000
    }
}
