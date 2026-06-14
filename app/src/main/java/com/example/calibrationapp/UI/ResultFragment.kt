package com.example.calibrationapp.UI

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.example.calibrationapp.R
import com.example.calibrationapp.databinding.FragmentResultBinding
import com.example.calibrationapp.utils.ArucoProcessor
import com.example.calibrationapp.utils.UserPreferences
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class ResultFragment : Fragment() {

    private var _binding: FragmentResultBinding? = null
    private val binding get() = _binding!!

    private lateinit var pendingViewModel: FraudPendingViewModel
    private var fraudDialog: AlertDialog? = null
    private var currentStackName = ""

    private data class FraudDetail(
        val dimension: String,
        val oldVal: Double,
        val newVal: Double,
        val pct: Double
    )

    private val onBackPressedCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (pendingViewModel.isPending() && fraudDialog?.isShowing == true) {
                Toast.makeText(requireContext(), "Please send the fraud alert email first", Toast.LENGTH_SHORT).show()
                return
            }
            isEnabled = false
            requireActivity().onBackPressed()
            isEnabled = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentResultBinding.inflate(inflater, container, false)
        pendingViewModel = ViewModelProvider(this).get(FraudPendingViewModel::class.java)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        currentStackName = arguments?.getString("stackName") ?: "stack1"
        binding.tvStackName.text = currentStackName

        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            currentStackName
        )

        val dimFile = File(baseDir, "dimensions.json")
        val oldDims = loadDimensions(dimFile)

        val (cameraMatrix, distCoeffs) = ArucoProcessor.loadCalibration(requireContext())

        Thread {
            val lengthCm = ArucoProcessor.measureFolder(
                File(baseDir, "length").absolutePath, 10f, cameraMatrix, distCoeffs,
                onlyNew = true
            )
            val heightCm = ArucoProcessor.measureFolder(
                File(baseDir, "height").absolutePath, 10f, cameraMatrix, distCoeffs,
                onlyNew = true
            )
            val depthCm = ArucoProcessor.measureFolder(
                File(baseDir, "depth").absolutePath, 10f, cameraMatrix, distCoeffs,
                onlyNew = true
            )

            saveDimensions(dimFile, lengthCm, heightCm, depthCm)
            renameNewFiles(File(baseDir, "length"))
            renameNewFiles(File(baseDir, "height"))
            renameNewFiles(File(baseDir, "depth"))

            requireActivity().runOnUiThread {
                binding.tvLength.text = "${"%.2f".format(lengthCm)} cm"
                binding.tvHeight.text = "${"%.2f".format(heightCm)} cm"
                binding.tvDepth.text = "${"%.2f".format(depthCm)} cm"

                if (oldDims != null) {
                    val lengthPct = showError(binding.tvLengthError, oldDims.first, lengthCm)
                    val heightPct = showError(binding.tvHeightError, oldDims.second, heightCm)
                    val depthPct = showError(binding.tvDepthError, oldDims.third, depthCm)

                    val fraudDetails = mutableListOf<FraudDetail>()

                    if (lengthPct > 10.0) fraudDetails.add(FraudDetail("LENGTH", oldDims.first, lengthCm, lengthPct))
                    if (heightPct > 10.0) fraudDetails.add(FraudDetail("HEIGHT", oldDims.second, heightCm, heightPct))
                    if (depthPct > 10.0) fraudDetails.add(FraudDetail("DEPTH", oldDims.third, depthCm, depthPct))

                    if (fraudDetails.isNotEmpty()) {
                        pendingViewModel.setPending(true)

                        val userEmail = UserPreferences.getEmail(requireContext())
                        val userName = UserPreferences.getName(requireContext())

                        if (userEmail.isEmpty()) {
                            Toast.makeText(requireContext(), "No registered email. Please login again.", Toast.LENGTH_LONG).show()
                            pendingViewModel.clearPending()
                            return@runOnUiThread
                        }

                        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                        val timestamp = sdf.format(Date())

                        // Build email body (plain text)
                        val emailBody = buildString {
                            appendLine("========================================")
                            appendLine("FRAUD DETECTION ALERT")
                            appendLine("========================================")
                            appendLine()
                            appendLine("Timestamp  : $timestamp")
                            appendLine("Stack Name : $currentStackName")
                            appendLine("Reported By: $userName ($userEmail)")
                            appendLine()
                            appendLine("--- Fraud Details ---")
                            fraudDetails.forEach { d ->
                                val oldFormatted = "%.2f".format(d.oldVal)
                                val newFormatted = "%.2f".format(d.newVal)
                                val pctFormatted = "%.1f".format(d.pct)
                                appendLine("Dimension  : ${d.dimension}")
                                appendLine("Previous   : $oldFormatted cm")
                                appendLine("New Value  : $newFormatted cm")
                                appendLine("Error      : $pctFormatted%")
                                appendLine()
                            }
                            appendLine("--- Device Info ---")
                            appendLine("Manufacturer: ${Build.MANUFACTURER}")
                            appendLine("Model       : ${Build.MODEL}")
                            appendLine("Android     : ${Build.VERSION.RELEASE}")
                            appendLine("========================================")
                            appendLine("This is an automated alert from CalibrationApp.")
                            appendLine("========================================")
                        }

                        // Show forced dialog
                        showForcedEmailDialog(userEmail, emailBody, fraudDetails)
                    }
                } else {
                    binding.tvLengthError.text = "First measurement"
                    binding.tvHeightError.text = "First measurement"
                    binding.tvDepthError.text = "First measurement"
                }
            }
        }.start()

        binding.btnNewStack.setOnClickListener {
            if (pendingViewModel.isPending()) {
                Toast.makeText(requireContext(), "Please send the fraud alert first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            findNavController().navigate(R.id.action_result_to_measurement)
        }

        binding.btnShare.setOnClickListener {
            if (pendingViewModel.isPending()) {
                Toast.makeText(requireContext(), "Please send the fraud alert first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val shareText = buildString {
                append("Stack: $currentStackName\n")
                append("Length: ${binding.tvLength.text}  ${binding.tvLengthError.text}\n")
                append("Height: ${binding.tvHeight.text}  ${binding.tvHeightError.text}\n")
                append("Depth:  ${binding.tvDepth.text}  ${binding.tvDepthError.text}\n")
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            startActivity(Intent.createChooser(intent, "Share Results"))
        }
    }

    private fun showForcedEmailDialog(userEmail: String, emailBody: String, fraudDetails: List<FraudDetail>) {
        fraudDialog?.dismiss()

        val detailsText = fraudDetails.joinToString("\n") { d ->
            "• ${d.dimension}: ${"%.1f".format(d.pct)}%"
        }

        fraudDialog = AlertDialog.Builder(requireContext())
            .setTitle("🚨 FRAUD DETECTED")
            .setMessage(
                "The following measurements have errors above 10%:\n\n$detailsText\n\n" +
                        "⚠️ You MUST send an alert email to proceed.\n\n" +
                        "Email will be sent to: $userEmail"
            )
            .setPositiveButton("SEND EMAIL") { _, _ ->
                try {
                    // Use ACTION_SEND with EXTRA_EMAIL for better compatibility
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_EMAIL, arrayOf(userEmail))
                        putExtra(Intent.EXTRA_SUBJECT, "🚨 FRAUD DETECTED — Stack: $currentStackName")
                        putExtra(Intent.EXTRA_TEXT, emailBody)
                    }
                    startActivity(Intent.createChooser(intent, "Send Fraud Alert"))
                    pendingViewModel.clearPending()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "No email app found. Please install Gmail or Outlook.", Toast.LENGTH_LONG).show()
                }
            }
            .setCancelable(false)
            .create()

        fraudDialog?.show()
    }

    override fun onResume() {
        super.onResume()
        if (pendingViewModel.isPending() && fraudDialog?.isShowing != true) {
            AlertDialog.Builder(requireContext())
                .setTitle("Fraud Alert Not Sent")
                .setMessage("You did not send the fraud alert email. Please send it now.\n\nPress OK to go back and send.")
                .setPositiveButton("OK") { _, _ ->
                    findNavController().navigate(R.id.action_result_to_measurement)
                }
                .setCancelable(false)
                .show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        fraudDialog?.dismiss()
        fraudDialog = null
        _binding = null
    }

    private fun showError(tv: TextView, oldVal: Double, newVal: Double): Double {
        if (oldVal == 0.0) {
            tv.text = "—"
            return 0.0
        }
        val diff = newVal - oldVal
        val pct = (diff / oldVal) * 100.0
        val absPct = kotlin.math.abs(pct)
        val sign = if (diff >= 0) "+" else ""
        tv.text = String.format("%s%.2f cm  (%.1f%%)", sign, diff, pct)
        tv.setTextColor(when {
            absPct <= 5.0 -> Color.parseColor("#2E7D32")
            absPct <= 10.0 -> Color.parseColor("#F57F17")
            else -> Color.parseColor("#C62828")
        })
        return absPct
    }

    private fun loadDimensions(file: File): Triple<Double, Double, Double>? {
        return try {
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            Triple(
                json.getDouble("length"),
                json.getDouble("height"),
                json.getDouble("depth")
            )
        } catch (e: Exception) { null }
    }

    private fun saveDimensions(file: File, l: Double, h: Double, d: Double) {
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            val json = JSONObject().apply {
                put("length", l)
                put("height", h)
                put("depth", d)
                put("timestamp", sdf.format(Date()))
            }
            file.writeText(json.toString(2))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun renameNewFiles(dir: File) {
        if (!dir.exists()) return
        val newFiles = dir.listFiles { f -> f.name.startsWith("new_") } ?: return
        newFiles.forEach { f ->
            val newName = f.name.removePrefix("new_")
            f.renameTo(File(dir, newName))
        }
    }
}