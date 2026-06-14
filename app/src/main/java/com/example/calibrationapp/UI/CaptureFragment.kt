package com.example.calibrationapp.UI

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.video.VideoCapture
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.calibrationapp.R
import com.example.calibrationapp.databinding.FragmentCaptureBinding
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.media.MediaActionSound

class CaptureFragment : Fragment() {

    private var _binding: FragmentCaptureBinding? = null
    private val binding get() = _binding!!

    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var isCapturing = false
    private lateinit var cameraExecutor: ExecutorService

    private var currentMeasureMode = "length"
    private var currentCameraTab = "photo"
    private var stackName = ""
    private var isRecording = false

    private var recordingSeconds = 0
    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            recordingSeconds++
            val mins = recordingSeconds / 60
            val secs = recordingSeconds % 60
            binding.tvRecordingTimer.text = "%02d:%02d".format(mins, secs)
            timerHandler.postDelayed(this, 1000)
        }
    }

    private val lengthPhotos = mutableListOf<String>()
    private val heightPhotos = mutableListOf<String>()
    private val depthPhotos = mutableListOf<String>()

    private val lengthVideo = mutableListOf<String>()
    private val heightVideo = mutableListOf<String>()
    private val depthVideo = mutableListOf<String>()

    private val lengthAutoVideo = mutableListOf<String>()
    private val heightAutoVideo = mutableListOf<String>()
    private val depthAutoVideo  = mutableListOf<String>()

    private var currentVideoFile: File? = null
    private val mediaSound = MediaActionSound()

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else Toast.makeText(requireContext(), "Needs camera permission!", Toast.LENGTH_SHORT).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCaptureBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        stackName = arguments?.getString("stackName") ?: "stack1"
        cameraExecutor = Executors.newSingleThreadExecutor()

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setupClickListeners()
        updateMeasureModeUI()
        updateCameraTabUI()
    }

    private fun setupClickListeners() {
        binding.btnTabPhoto.setOnClickListener { switchCameraTab("photo") }
        binding.btnTabVideo.setOnClickListener { switchCameraTab("video") }
        binding.btnTabAutoVideo.setOnClickListener { switchCameraTab("auto_video") }

        binding.btnLength.setOnClickListener { switchMeasureMode("length") }
        binding.btnHeight.setOnClickListener { switchMeasureMode("height") }
        binding.btnDepth.setOnClickListener { switchMeasureMode("depth") }

        binding.btnCapture.setOnClickListener { takePhoto() }
        binding.btnSave.setOnClickListener { saveStack() }

        binding.btnRecord.setOnClickListener {
            if (!isRecording) startRecording() else stopRecording()
        }
        binding.btnCaptureVideo.setOnClickListener { takePhoto() }
        binding.btnSaveVideo.setOnClickListener { saveStack() }

        binding.btnAutoRecord.setOnClickListener {
            if (!isRecording) startRecording() else stopRecording()
        }
        binding.btnAutoSave.setOnClickListener { saveStack() }
    }

    private fun switchCameraTab(tab: String) {
        if (tab == currentCameraTab) return
        if (isRecording) {
            stopRecording()
            Toast.makeText(requireContext(), "Recording stopped — tab changed", Toast.LENGTH_SHORT).show()
        }
        currentCameraTab = tab
        updateCameraTabUI()
        updateMeasureModeUI()
        startCamera()
    }

    private fun updateCameraTabUI() {
        val isPhoto     = currentCameraTab == "photo"
        val isVideo     = currentCameraTab == "video"
        val isAutoVideo = currentCameraTab == "auto_video"

        binding.btnTabPhoto.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (isPhoto) 0xFF2E7D32.toInt() else 0x00000000
            )
            setTextColor(if (isPhoto) 0xFFFFFFFF.toInt() else 0xFF9E9E9E.toInt())
        }
        binding.btnTabVideo.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (isVideo) 0xFFC62828.toInt() else 0x00000000
            )
            setTextColor(if (isVideo) 0xFFFFFFFF.toInt() else 0xFF9E9E9E.toInt())
        }
        binding.btnTabAutoVideo.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (isAutoVideo) 0xFF1565C0.toInt() else 0x00000000
            )
            setTextColor(if (isAutoVideo) 0xFFFFFFFF.toInt() else 0xFF9E9E9E.toInt())
        }

        binding.layoutPhotoActions.visibility     = if (isPhoto)     View.VISIBLE else View.GONE
        binding.layoutVideoActions.visibility     = if (isVideo)     View.VISIBLE else View.GONE
        binding.layoutAutoVideoActions.visibility = if (isAutoVideo) View.VISIBLE else View.GONE
    }

    private fun switchMeasureMode(mode: String) {
        if (mode == currentMeasureMode) return
        if (isRecording) {
            stopRecording()
            Toast.makeText(requireContext(), "Recording saved — $currentMeasureMode", Toast.LENGTH_SHORT).show()
        }
        currentMeasureMode = mode
        updateMeasureModeUI()
        updateCameraTabUI()
    }

    private fun updateMeasureModeUI() {
        val modeEmoji = when (currentMeasureMode) {
            "length" -> "📐 Length"
            "height" -> "↕ Height"
            "depth"  -> "⬛ Depth"
            else -> currentMeasureMode
        }
        binding.tvMode.text = modeEmoji

        val photoCount = currentModePhotos().size
        val videoCount = currentModeVideos().size
        binding.tvCounter.text = when (currentCameraTab) {
            "video"      -> "$photoCount photos · $videoCount video"
            "auto_video" -> "${currentModeAutoVideos().size} auto video"
            else         -> "$photoCount photos"
        }

        val green       = 0xFF2E7D32.toInt()
        val transparent = 0x00000000
        val grey        = 0xFF9E9E9E.toInt()

        binding.btnLength.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (currentMeasureMode == "length") green else transparent)
        binding.btnLength.setTextColor(if (currentMeasureMode == "length") 0xFFFFFFFF.toInt() else grey)

        binding.btnHeight.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (currentMeasureMode == "height") green else transparent)
        binding.btnHeight.setTextColor(if (currentMeasureMode == "height") 0xFFFFFFFF.toInt() else grey)

        binding.btnDepth.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (currentMeasureMode == "depth") green else transparent)
        binding.btnDepth.setTextColor(if (currentMeasureMode == "depth") 0xFFFFFFFF.toInt() else grey)
    }

    private fun currentModePhotos(): MutableList<String> = when (currentMeasureMode) {
        "length" -> lengthPhotos
        "height" -> heightPhotos
        else     -> depthPhotos
    }

    private fun currentModeVideos(): MutableList<String> = when (currentMeasureMode) {
        "length" -> lengthVideo
        "height" -> heightVideo
        else     -> depthVideo
    }

    private fun currentModeAutoVideos(): MutableList<String> = when (currentMeasureMode) {
        "length" -> lengthAutoVideo
        "height" -> heightAutoVideo
        else     -> depthAutoVideo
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

            when (currentCameraTab) {
                "video" -> {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.HD))
                        .build()
                    videoCapture = VideoCapture.withOutput(recorder)
                    cameraProvider.bindToLifecycle(
                        viewLifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview, imageCapture, videoCapture
                    )
                }
                "auto_video" -> {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.HD))
                        .build()
                    videoCapture = VideoCapture.Builder(recorder)
                        .setTargetFrameRate(android.util.Range(1, 2))
                        .build()
                    cameraProvider.bindToLifecycle(
                        viewLifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview, videoCapture!!
                    )
                }
                else -> {
                    videoCapture = null
                    cameraProvider.bindToLifecycle(
                        viewLifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview, imageCapture
                    )
                }
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun takePhoto() {
        if (isCapturing) return
        isCapturing = true
        mediaSound.play(MediaActionSound.SHUTTER_CLICK)

        val photoFile = File(
            requireContext().cacheDir,
            "${currentMeasureMode}_${System.currentTimeMillis()}.jpg"
        )

        imageCapture?.takePicture(
            ImageCapture.OutputFileOptions.Builder(photoFile).build(),
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    currentModePhotos().add(photoFile.absolutePath)
                    updateMeasureModeUI()
                }
                override fun onError(exc: ImageCaptureException) {
                    isCapturing = false
                    Toast.makeText(requireContext(), "Photo failed: ${exc.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun startRecording() {
        val vc = videoCapture ?: run {
            Toast.makeText(requireContext(), "Video capture not ready", Toast.LENGTH_SHORT).show()
            return
        }

        currentVideoFile = File(
            requireContext().cacheDir,
            "${currentMeasureMode}_${System.currentTimeMillis()}.mp4"
        )

        val outputOptions = FileOutputOptions.Builder(currentVideoFile!!).build()

        activeRecording = vc.output
            .prepareRecording(requireContext(), outputOptions)
            .start(ContextCompat.getMainExecutor(requireContext())) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        isRecording = true
                        mediaSound.play(MediaActionSound.START_VIDEO_RECORDING)
                        startRecordingTimer()
                        showRecordingIndicator(true)
                        if (currentCameraTab == "auto_video") {
                            binding.btnAutoRecord.text = "⏹ Stop Rec"
                            binding.btnAutoRecord.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
                        } else {
                            binding.btnRecord.text = "⏹ Stop Rec"
                            binding.btnRecord.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
                        }
                    }
                    is VideoRecordEvent.Finalize -> {
                        isRecording = false
                        mediaSound.play(MediaActionSound.STOP_VIDEO_RECORDING)
                        stopRecordingTimer()
                        showRecordingIndicator(false)
                        if (currentCameraTab == "auto_video") {
                            binding.btnAutoRecord.text = "⏺ Start Rec"
                            binding.btnAutoRecord.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(0xFF1565C0.toInt())
                        } else {
                            binding.btnRecord.text = "⏺ Start Rec"
                            binding.btnRecord.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(0xFFC62828.toInt())
                        }

                        if (!event.hasError()) {
                            currentVideoFile?.absolutePath?.let { path ->
                                if (currentCameraTab == "auto_video") {
                                    currentModeAutoVideos().add(path)
                                } else {
                                    currentModeVideos().add(path)
                                }
                                updateMeasureModeUI()
                            }
                        } else {
                            Toast.makeText(
                                requireContext(),
                                "Recording error: ${event.error}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    else -> {}
                }
            }
    }

    private fun stopRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    private fun startRecordingTimer() {
        recordingSeconds = 0
        timerHandler.post(timerRunnable)
    }

    private fun stopRecordingTimer() {
        timerHandler.removeCallbacks(timerRunnable)
        recordingSeconds = 0
    }

    private fun showRecordingIndicator(show: Boolean) {
        binding.layoutRecordingIndicator.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun saveStack() {
        if (isRecording) {
            stopRecording()
            Handler(Looper.getMainLooper()).postDelayed({ doSave() }, 800)
            return
        }
        doSave()
    }

    private fun doSave() {
        val allEmpty = lengthPhotos.isEmpty() && heightPhotos.isEmpty() && depthPhotos.isEmpty()
                && lengthVideo.isEmpty() && heightVideo.isEmpty() && depthVideo.isEmpty()
                && lengthAutoVideo.isEmpty() && heightAutoVideo.isEmpty() && depthAutoVideo.isEmpty()

        if (allEmpty) {
            Toast.makeText(requireContext(), "No video and photo!", Toast.LENGTH_SHORT).show()
            return
        }

        val baseDir = File(
            android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOCUMENTS
            ),
            stackName
        )

        val dirs = mapOf(
            "length" to File(baseDir, "length"),
            "height" to File(baseDir, "height"),
            "depth"  to File(baseDir, "depth")
        )
        dirs.values.forEach { it.mkdirs() }

        copyFiles(lengthPhotos, dirs["length"]!!, "new_img")
        copyFiles(heightPhotos, dirs["height"]!!, "new_img")
        copyFiles(depthPhotos,  dirs["depth"]!!,  "new_img")

        copyFiles(lengthVideo, dirs["length"]!!, "new_video")
        copyFiles(heightVideo, dirs["height"]!!, "new_video")
        copyFiles(depthVideo,  dirs["depth"]!!,  "new_video")

        copyFiles(lengthAutoVideo, dirs["length"]!!, "new_autovideo")
        copyFiles(heightAutoVideo, dirs["height"]!!, "new_autovideo")
        copyFiles(depthAutoVideo,  dirs["depth"]!!,  "new_autovideo")

        Toast.makeText(requireContext(), "Saved: ${baseDir.absolutePath}", Toast.LENGTH_LONG).show()

        val bundle = Bundle().apply { putString("stackName", stackName) }
        findNavController().navigate(R.id.action_capture_to_result, bundle)
    }

    private fun copyFiles(paths: List<String>, destDir: File, prefix: String) {
        paths.forEachIndexed { index, path ->
            val src = File(path)
            val ext = src.extension
            val dest = File(destDir, "${prefix}_${index + 1}.${ext}")
            src.copyTo(dest, overwrite = true)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        if (isRecording) stopRecording()
        stopRecordingTimer()
        mediaSound.release()
        cameraExecutor.shutdown()
        _binding = null
    }
}