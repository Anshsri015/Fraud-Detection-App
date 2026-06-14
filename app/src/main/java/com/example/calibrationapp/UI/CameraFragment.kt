package com.example.calibrationapp.UI

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.calibrationapp.R
import com.example.calibrationapp.ViewModel.CalibrationViewModel
import com.example.calibrationapp.databinding.FragmentCameraBinding
import com.example.calibrationapp.utils.AppLogger
import java.io.File
import android.media.MediaActionSound
class CameraFragment : Fragment() {

    private var _binding: FragmentCameraBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CalibrationViewModel by activityViewModels()
    private var imageCapture: ImageCapture? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {

        Toast.makeText(requireContext(), "Press submit", Toast.LENGTH_SHORT).show()
    }
    private val mediaSound = MediaActionSound()
    private var currentCameraTab= "photo"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCameraBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        binding.btnCapture.setOnClickListener { takePhoto() }
        binding.btnSubmit.setOnClickListener { runCalibration() }

        viewModel.photoCount.observe(viewLifecycleOwner) { count ->
            binding.tvCounter.text = "$count / 30"
            if (count >= 30) {
                binding.btnSubmit.visibility = View.VISIBLE
            }
        }
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                android.net.Uri.parse("package:${requireContext().packageName}")
            )
            storagePermissionLauncher.launch(intent)
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                viewLifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageCapture
            )
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private var isCapturing = false

    private fun takePhoto() {
        if (viewModel.photoCount.value ?: 0 >= 30) return
        if (isCapturing) return
        isCapturing = true

        mediaSound.play(MediaActionSound.SHUTTER_CLICK)

        val photoFile = File(
            requireContext().cacheDir,
            "calib_${System.currentTimeMillis()}.jpg"
        )

        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        imageCapture?.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    viewModel.onPhotoCaptured(photoFile.absolutePath)
                }
                override fun onError(exc: ImageCaptureException) {
                    isCapturing = false
                }
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mediaSound.release()
        _binding = null
    }

    private fun runCalibration() {

        if (!hasStoragePermission()) {
            Toast.makeText(
                requireContext(),
                "Need storage permission — allow it, then press Submit",
                Toast.LENGTH_LONG
            ).show()
            requestStoragePermission()
            return
        }

        val photos = viewModel.tempPhotoPaths
        if (photos.isEmpty()) return

        val progressDialog = android.app.ProgressDialog(requireContext())
        progressDialog.setMessage("Calibration is started...")
        progressDialog.setCancelable(false)
        progressDialog.show()

        var seconds = 0
        val timer = java.util.Timer()
        timer.scheduleAtFixedRate(object : java.util.TimerTask() {
            override fun run() {
                seconds++
                requireActivity().runOnUiThread {
                    progressDialog.setMessage("Calibration is started... ${seconds}s")
                }
            }
        }, 1000, 1000)

        Thread {
            val checkerboard = org.opencv.core.Size(8.0, 5.0)
            val squareSize = 0.03f

            val objPoints = mutableListOf<org.opencv.core.Mat>()
            val imgPoints = mutableListOf<org.opencv.core.Mat>()
            var imageSize: org.opencv.core.Size? = null

            for (path in photos) {
                val img = org.opencv.imgcodecs.Imgcodecs.imread(path)
                if (img.empty()) continue

                val gray = org.opencv.core.Mat()
                org.opencv.imgproc.Imgproc.cvtColor(img, gray, org.opencv.imgproc.Imgproc.COLOR_BGR2GRAY)

                val corners = org.opencv.core.MatOfPoint2f()
                val found = org.opencv.calib3d.Calib3d.findChessboardCorners(gray, checkerboard, corners)

                if (found) {
                    val criteria = org.opencv.core.TermCriteria(
                        org.opencv.core.TermCriteria.EPS + org.opencv.core.TermCriteria.MAX_ITER, 30, 0.001
                    )
                    org.opencv.imgproc.Imgproc.cornerSubPix(
                        gray, corners, org.opencv.core.Size(11.0, 11.0),
                        org.opencv.core.Size(-1.0, -1.0), criteria
                    )

                    val objp = org.opencv.core.MatOfPoint3f()
                    val pts = mutableListOf<org.opencv.core.Point3>()
                    for (i in 0 until 5) {
                        for (j in 0 until 8) {
                            pts.add(org.opencv.core.Point3(
                                j * squareSize.toDouble(),
                                i * squareSize.toDouble(),
                                0.0
                            ))
                        }
                    }
                    objp.fromList(pts)
                    objPoints.add(objp)
                    imgPoints.add(corners)
                    imageSize = gray.size()
                }
            }

            if (objPoints.isEmpty()) {
                requireActivity().runOnUiThread {
                    timer.cancel()
                    progressDialog.dismiss()
                    android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Error")
                        .setMessage("No chessbaord detected! Take again from different angle.")
                        .setPositiveButton("OK") { d, _ -> d.dismiss() }
                        .show()
                }
                return@Thread
            }

            val cameraMatrix = org.opencv.core.Mat()
            val distCoeffs = org.opencv.core.Mat()
            val rvecs = mutableListOf<org.opencv.core.Mat>()
            val tvecs = mutableListOf<org.opencv.core.Mat>()

            org.opencv.calib3d.Calib3d.calibrateCamera(
                objPoints, imgPoints, imageSize!!,
                cameraMatrix, distCoeffs, rvecs, tvecs
            )

            AppLogger.section("CALIBRATION")
            AppLogger.d("CameraFragment", "Photos used: ${objPoints.size} / ${photos.size}")
            AppLogger.d("CameraFragment", "Image size: $imageSize")
            AppLogger.d("CameraFragment", "Camera Matrix:\n${cameraMatrix.dump()}")
            AppLogger.d("CameraFragment", "Dist Coeffs: ${distCoeffs.dump()}")

            val result = "Camera Matrix:\n${cameraMatrix.dump()}\n\nDistortion:\n${distCoeffs.dump()}"
            android.util.Log.d("Calibration", result)

            requireActivity().runOnUiThread {
                timer.cancel()
                progressDialog.dismiss()
                saveCalibration(cameraMatrix, distCoeffs)

                android.app.AlertDialog.Builder(requireContext())
                    .setTitle("Calibration Complete")
                    .setMessage(result)
                    .setPositiveButton("OK") { d, _ ->
                        d.dismiss()
                        findNavController().navigate(R.id.action_camera_to_measurement)
                    }
                    .show()
            }
        }.start()
    }

    private fun saveCalibration(
        cameraMatrix: org.opencv.core.Mat,
        distCoeffs: org.opencv.core.Mat
    ) {
        val data = """
{
    "cameraMatrix": [
        [${cameraMatrix.get(0,0)[0]}, ${cameraMatrix.get(0,1)[0]}, ${cameraMatrix.get(0,2)[0]}],
        [${cameraMatrix.get(1,0)[0]}, ${cameraMatrix.get(1,1)[0]}, ${cameraMatrix.get(1,2)[0]}],
        [${cameraMatrix.get(2,0)[0]}, ${cameraMatrix.get(2,1)[0]}, ${cameraMatrix.get(2,2)[0]}]
    ],
    "distCoeffs": [
        ${distCoeffs.get(0,0)[0]},
        ${distCoeffs.get(0,1)[0]},
        ${distCoeffs.get(0,2)[0]},
        ${distCoeffs.get(0,3)[0]},
        ${distCoeffs.get(0,4)[0]}
    ]
}
        """.trimIndent()

        val file = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "camera_calibration.json"
        )
        file.parentFile?.mkdirs()
        file.writeText(data)

        requireContext().getSharedPreferences("calibration", Context.MODE_PRIVATE)
            .edit()
            .putString("calib_path", file.absolutePath)
            .apply()

        android.util.Log.d("Calibration", "Saved to: ${file.absolutePath}")
        Toast.makeText(requireContext(), "Calibration saved!", Toast.LENGTH_SHORT).show()
    }
}