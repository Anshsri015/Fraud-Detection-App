package com.example.calibrationapp

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.enableEdgeToEdge
import androidx.navigation.findNavController
import com.example.calibrationapp.utils.AppLogger
import com.example.calibrationapp.utils.UserPreferences
import java.io.File

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        org.opencv.android.OpenCVLoader.initLocal()

        setSupportActionBar(findViewById(R.id.toolbar))

        if (savedInstanceState == null) {
            findViewById<androidx.fragment.app.FragmentContainerView>(R.id.nav_host_fragment)
                .post {
                    val navController = findNavController(R.id.nav_host_fragment)

                    when {
                        // Pehli baar — register nahi kiya
                        !UserPreferences.isRegistered(this) -> {
                            navController.navigate(R.id.registerFragment)
                        }

                        // Registered hai but logged in nahi
                        !UserPreferences.isLoggedIn(this) -> {
                            navController.navigate(R.id.loginFragment)
                        }

                        // Logged in hai — calibration check karo
                        else -> {
                            val prefs = getSharedPreferences("calibration", MODE_PRIVATE)
                            val calibPath = prefs.getString("calib_path", null)

                            if (calibPath != null && File(calibPath).exists()) {
                                navController.navigate(R.id.measurementFragment)
                            } else {
                                navController.navigate(R.id.instructionFragment)
                            }
                        }
                    }
                }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.menu_stacks -> {
                findNavController(R.id.nav_host_fragment).navigate(R.id.stackListFragment)
                true
            }
            R.id.menu_share_logs -> {
                shareLogs()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun shareLogs() {
        val prefs = getSharedPreferences("calibration", MODE_PRIVATE)
        val calibPath = prefs.getString("calib_path", null)
        val userName  = UserPreferences.getName(this)
        val userEmail = UserPreferences.getEmail(this)

        val header = buildString {
            appendLine("========================================")
            appendLine("CalibrationApp Report")
            appendLine("Generated: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}")
            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} | Android ${android.os.Build.VERSION.RELEASE}")
            appendLine("User: $userName ($userEmail)")
            appendLine("Calibration: ${if (calibPath != null && File(calibPath).exists()) "✓ Done" else "✗ Not done"}")
            appendLine("========================================")
            appendLine()
        }

        val fullReport = header + AppLogger.getReport()

        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "CalibrationApp Report")
            putExtra(android.content.Intent.EXTRA_TEXT, fullReport)
        }
        startActivity(android.content.Intent.createChooser(shareIntent, "Share Report"))
    }
}