package com.example.calibrationapp.ViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import java.io.File
import android.media.MediaActionSound

class CalibrationViewModel : ViewModel() {

    private val _photoCount = MutableLiveData(0)
    val photoCount: LiveData<Int> = _photoCount

    private val _tempPhotoPaths = mutableListOf<String>()
    val tempPhotoPaths: List<String> get() = _tempPhotoPaths

    fun onPhotoCaptured(filePath: String) {
        _tempPhotoPaths.add(filePath)
        _photoCount.value = _tempPhotoPaths.size
    }

    fun deleteTempPhotos() {
        _tempPhotoPaths.forEach { File(it).delete() }
        _tempPhotoPaths.clear()
        _photoCount.value = 0
    }
}