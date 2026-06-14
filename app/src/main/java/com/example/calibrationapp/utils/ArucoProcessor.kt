package com.example.calibrationapp.utils

import android.content.Context
import android.util.Log
import org.opencv.calib3d.Calib3d
import org.opencv.core.*
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import java.io.File

object ArucoProcessor {

    private const val TAG = "ArucoProcessor"

    fun loadCalibration(context: Context): Pair<Mat?, Mat?> {
        return try {
            val prefs = context.getSharedPreferences("calibration", Context.MODE_PRIVATE)
            val path = prefs.getString("calib_path", null) ?: return Pair(null, null)

            val json = org.json.JSONObject(File(path).readText())

            val camArray = json.getJSONArray("cameraMatrix")
            val cameraMatrix = Mat(3, 3, CvType.CV_64F)
            for (i in 0 until 3) {
                val row = camArray.getJSONArray(i)
                for (j in 0 until 3) {
                    cameraMatrix.put(i, j, row.getDouble(j))
                }
            }

            val distArray = json.getJSONArray("distCoeffs")
            val distCoeffs = Mat(1, 5, CvType.CV_64F)
            for (i in 0 until 5) {
                distCoeffs.put(0, i, distArray.getDouble(i))
            }

            AppLogger.d(TAG, "Calibration loaded from: $path")
            Pair(cameraMatrix, distCoeffs)
        } catch (e: Exception) {
            Log.e(TAG, "Calibration load failed: ${e.message}")
            AppLogger.e(TAG, "Calibration load failed: ${e.message}")
            Pair(null, null)
        }
    }

    fun detectMarkers(gray: Mat): Pair<List<Mat>, Mat> {
        val corners = mutableListOf<Mat>()
        val ids = Mat()

        try {
            val dict = Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50)
            val params = DetectorParameters()
            val detector = ArucoDetector(dict, params)
            val cornersList = mutableListOf<Mat>()
            detector.detectMarkers(gray, cornersList, ids)
            corners.addAll(cornersList)
        } catch (e: Exception) {
            Log.e(TAG, "Detect failed: ${e.message}")
            AppLogger.e(TAG, "Detect failed: ${e.message}")
        }

        return Pair(corners, ids)
    }

    fun poseDistanceCm(
        cornersA: Mat,
        cornersB: Mat,
        markerSizeCm: Float,
        cameraMatrix: Mat,
        distCoeffs: Mat
    ): Double? {
        return try {
            val h = (markerSizeCm / 2.0)
            val objPts = MatOfPoint3f(
                Point3(-h,  h, 0.0),
                Point3( h,  h, 0.0),
                Point3( h, -h, 0.0),
                Point3(-h, -h, 0.0)
            )

            val tvecs = mutableListOf<DoubleArray>()

            for (c in listOf(cornersA, cornersB)) {
                val pts = Array(4) { i ->
                    Point(c.get(0, i)[0], c.get(0, i)[1])
                }
                val imgPts = MatOfPoint2f(*pts)

                val rvec = Mat()
                val tvec = Mat()
                val ok = Calib3d.solvePnP(
                    objPts, imgPts, cameraMatrix, MatOfDouble(distCoeffs),
                    rvec, tvec, false, Calib3d.SOLVEPNP_ITERATIVE
                )

                if (!ok) {
                    AppLogger.e(TAG, "solvePnP failed for one marker")
                    return null
                }
                tvecs.add(doubleArrayOf(tvec.get(0,0)[0], tvec.get(1,0)[0], tvec.get(2,0)[0]))
            }

            val dx = tvecs[0][0] - tvecs[1][0]
            val dy = tvecs[0][1] - tvecs[1][1]
            val dz = tvecs[0][2] - tvecs[1][2]
            val dist = Math.sqrt(dx*dx + dy*dy + dz*dz)

            AppLogger.d(TAG, "solvePnP ok | dist: ${"%.2f".format(dist)} cm")
            dist

        } catch (e: Exception) {
            Log.e(TAG, "Pose distance failed: ${e.message}")
            AppLogger.e(TAG, "Pose distance failed: ${e.message}")
            null
        }
    }

    fun processImage(
        imagePath: String,
        markerSizeCm: Float,
        cameraMatrix: Mat?,
        distCoeffs: Mat?
    ): Map<String, Any?> {
        val img = Imgcodecs.imread(imagePath)
        if (img.empty()) {
            AppLogger.e(TAG, "Image empty / not readable: $imagePath")
            return emptyMap()
        }

        val gray = Mat()
        Imgproc.cvtColor(img, gray, Imgproc.COLOR_BGR2GRAY)

        val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
        clahe.apply(gray, gray)

        val (corners, ids) = detectMarkers(gray)

        if (ids.rows() < 2) {
            AppLogger.e(TAG, "✗ ${File(imagePath).name} → markers found: ${ids.rows()} (need 2)")
            return emptyMap()
        }

        val id1 = ids.get(0, 0)[0].toInt()
        val id2 = ids.get(1, 0)[0].toInt()

        var distPoseCm: Double? = null
        if (cameraMatrix != null && distCoeffs != null) {
            distPoseCm = poseDistanceCm(
                corners[0], corners[1],
                markerSizeCm, cameraMatrix, distCoeffs
            )
        }

        Log.d(TAG, "Marker $id1 <-> $id2 | Pose: $distPoseCm cm")

        return mapOf(
            "id1" to id1,
            "id2" to id2,
            "dist_pose_cm" to distPoseCm
        )
    }

    // ✅ NEW — video se frames extract karo 500ms interval pe
    private fun extractFramesFromVideo(videoPath: String, destDir: File): List<File> {
        val retriever = android.media.MediaMetadataRetriever()
        val frames = mutableListOf<File>()

        try {
            retriever.setDataSource(videoPath)
            val durationMs = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLong() ?: return frames

            AppLogger.d(TAG, "Video: ${File(videoPath).name} | duration: ${durationMs}ms")

            var timeMs = 0L
            var index = 0
            while (timeMs <= durationMs) {
                val bitmap = retriever.getFrameAtTime(
                    timeMs * 1000L,
                    android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                if (bitmap != null) {
                    val frameFile = File(destDir, "frame_${index}.jpg")
                    java.io.FileOutputStream(frameFile).use { out ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    bitmap.recycle()
                    frames.add(frameFile)
                    index++
                }
                timeMs += 500
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Frame extract failed: ${e.message}")
        } finally {
            retriever.release()
        }

        AppLogger.d(TAG, "Frames extracted: ${frames.size}")
        return frames
    }

    // ✅ NEW — ek frame mein saare consecutive pairs return karo
    // return: Map<Pair<id1,id2>, Pair<distance, rvecMagnitude>>
    fun processImageAllPairs(
        imagePath: String,
        markerSizeCm: Float,
        cameraMatrix: Mat?,
        distCoeffs: Mat?
    ): Map<Pair<Int, Int>, Pair<Double, Double>> {
        val img = Imgcodecs.imread(imagePath)
        if (img.empty()) return emptyMap()

        val gray = Mat()
        Imgproc.cvtColor(img, gray, Imgproc.COLOR_BGR2GRAY)
        val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
        clahe.apply(gray, gray)

        val (corners, ids) = detectMarkers(gray)
        if (ids.rows() < 2 || cameraMatrix == null || distCoeffs == null) return emptyMap()

        // IDs sort karo — consecutive pairs ke liye
        val markerData = (0 until ids.rows()).map { i ->
            ids.get(i, 0)[0].toInt() to corners[i]
        }.sortedBy { it.first }

        val result = mutableMapOf<Pair<Int, Int>, Pair<Double, Double>>()

        for (i in 0 until markerData.size - 1) {
            val (id1, corner1) = markerData[i]
            val (id2, corner2) = markerData[i + 1]

            // Sirf consecutive IDs (0-1, 1-2, 2-3...)
            if (id2 - id1 != 1) continue

            val pair = Pair(id1, id2)

            try {
                val h = (markerSizeCm / 2.0)
                val objPts = MatOfPoint3f(
                    Point3(-h,  h, 0.0),
                    Point3( h,  h, 0.0),
                    Point3( h, -h, 0.0),
                    Point3(-h, -h, 0.0)
                )

                val pts1 = Array(4) { j -> Point(corner1.get(0, j)[0], corner1.get(0, j)[1]) }
                val rvec1 = Mat(); val tvec1 = Mat()
                val ok1 = Calib3d.solvePnP(
                    objPts, MatOfPoint2f(*pts1), cameraMatrix, MatOfDouble(distCoeffs),
                    rvec1, tvec1, false, Calib3d.SOLVEPNP_ITERATIVE
                )

                val pts2 = Array(4) { j -> Point(corner2.get(0, j)[0], corner2.get(0, j)[1]) }
                val rvec2 = Mat(); val tvec2 = Mat()
                val ok2 = Calib3d.solvePnP(
                    objPts, MatOfPoint2f(*pts2), cameraMatrix, MatOfDouble(distCoeffs),
                    rvec2, tvec2, false, Calib3d.SOLVEPNP_ITERATIVE
                )

                if (!ok1 || !ok2) continue

                val dx = tvec1.get(0,0)[0] - tvec2.get(0,0)[0]
                val dy = tvec1.get(1,0)[0] - tvec2.get(1,0)[0]
                val dz = tvec1.get(2,0)[0] - tvec2.get(2,0)[0]
                val dist = Math.sqrt(dx*dx + dy*dy + dz*dz)

                // Dono markers ka rvec magnitude average
                val rvecMag1 = Math.sqrt(
                    Math.pow(rvec1.get(0,0)[0], 2.0) +
                            Math.pow(rvec1.get(1,0)[0], 2.0) +
                            Math.pow(rvec1.get(2,0)[0], 2.0)
                )
                val rvecMag2 = Math.sqrt(
                    Math.pow(rvec2.get(0,0)[0], 2.0) +
                            Math.pow(rvec2.get(1,0)[0], 2.0) +
                            Math.pow(rvec2.get(2,0)[0], 2.0)
                )
                val rvecMag = (rvecMag1 + rvecMag2) / 2.0

                result[pair] = Pair(dist, rvecMag)
                AppLogger.d(TAG, "Pair $pair → dist=${"%.2f".format(dist)}cm rvec=${"%.3f".format(rvecMag)}")

            } catch (e: Exception) {
                AppLogger.e(TAG, "Pair $pair failed: ${e.message}")
            }
        }

        return result
    }

    // ✅ UPDATED — auto video support added
    fun measureFolder(
        folderPath: String,
        markerSizeCm: Float,
        cameraMatrix: Mat?,
        distCoeffs: Mat?,
        onlyNew: Boolean = false
    ): Double {
        val folder = File(folderPath)

        AppLogger.section("MEASURE FOLDER: ${folder.name}")
        AppLogger.d(TAG, "Path: $folderPath")
        AppLogger.d(TAG, "Folder exists: ${folder.exists()}")

        if (!folder.exists()) return 0.0

        // Normal images
        val images = folder.listFiles { f ->
            f.extension == "jpg" && (if (onlyNew) f.name.startsWith("new_") else true)
        }?.toMutableList() ?: mutableListOf()

        // Normal videos (new_video prefix)
        val videos = folder.listFiles { f ->
            f.extension == "mp4" &&
                    !f.name.startsWith("new_autovideo") &&
                    !f.name.startsWith("autovideo") &&
                    (if (onlyNew) f.name.startsWith("new_video") else true)
        } ?: emptyArray()

        // ✅ NEW — Auto videos (new_autovideo prefix)
        val autoVideos = folder.listFiles { f ->
            f.extension == "mp4" &&
                    (if (onlyNew) f.name.startsWith("new_autovideo") else f.name.startsWith("autovideo"))
        } ?: emptyArray()

        val tempDir = File(folder, "_temp_frames")
        tempDir.mkdirs()

        // Normal video frames — existing flow
        for (video in videos) {
            val frames = extractFramesFromVideo(video.absolutePath, tempDir)
            images.addAll(frames)
        }

        // Normal images process karo
        var imgTotal = 0.0
        var count = 0
        var failed = 0

        AppLogger.d(TAG, "Images to process: ${images.size}")

        for (img in images.sorted()) {
            val result = processImage(img.absolutePath, markerSizeCm, cameraMatrix, distCoeffs)
            val dist = result["dist_pose_cm"] as? Double
            if (dist != null) {
                AppLogger.d(TAG, "✓ ${img.name} → ${"%.2f".format(dist)} cm")
                imgTotal += dist
                count++
            } else {
                AppLogger.e(TAG, "✗ ${img.name} → failed")
                failed++
            }
        }

        AppLogger.d(TAG, "Images: $count ok | $failed failed | total=${"%.2f".format(imgTotal)}cm")

        // ✅ NEW — Auto video: best frame per pair (lowest rvec)
        var autoTotal = 0.0

        if (autoVideos.isNotEmpty()) {
            AppLogger.section("AUTO VIDEO PROCESSING")
            AppLogger.d(TAG, "Auto videos: ${autoVideos.size}")

            // Pair<id1,id2> → Pair<bestDist, bestRvecMag>
            val bestPerPair = mutableMapOf<Pair<Int, Int>, Pair<Double, Double>>()

            for (video in autoVideos) {
                AppLogger.d(TAG, "Processing: ${video.name}")
                val frames = extractFramesFromVideo(video.absolutePath, tempDir)

                for (frame in frames) {
                    val pairs = processImageAllPairs(
                        frame.absolutePath, markerSizeCm, cameraMatrix, distCoeffs
                    )
                    for ((pair, distAndRvec) in pairs) {
                        val (dist, rvecMag) = distAndRvec
                        val current = bestPerPair[pair]
                        // Lowest rvec = most frontal = best frame
                        if (current == null || rvecMag < current.second) {
                            bestPerPair[pair] = distAndRvec
                            AppLogger.d(TAG, "Pair $pair → new best rvec=${"%.3f".format(rvecMag)} dist=${"%.2f".format(dist)}cm")
                        }
                    }
                }
            }

            for ((pair, distAndRvec) in bestPerPair) {
                AppLogger.d(TAG, "✓ Final pair $pair → ${"%.2f".format(distAndRvec.first)}cm")
                autoTotal += distAndRvec.first
            }

            AppLogger.d(TAG, "Auto total: ${"%.2f".format(autoTotal)}cm from ${bestPerPair.size} pairs")
        }

        // Cleanup temp frames
        tempDir.deleteRecursively()

        val grandTotal = imgTotal + autoTotal
        AppLogger.d(TAG, "Grand total: ${"%.2f".format(grandTotal)}cm")
        Log.d(TAG, "Total: $grandTotal cm")

        return grandTotal
    }
}