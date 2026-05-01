package com.example.gemmachat

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream

object ModelLoader {

    fun copyModelIfNeeded(context: Context): String {
        val fileName = "gemma.task"
        // Get the path where "adb push" actually places files on the device
        val externalFilesDir = context.getExternalFilesDir(null)
        Log.d("GemmaChat", "External files dir: ${externalFilesDir?.absolutePath}")
        val outFile = File(externalFilesDir, fileName)

        if (!outFile.exists()) {
            return outFile.absolutePath
        }
        return outFile.absolutePath
    }
}