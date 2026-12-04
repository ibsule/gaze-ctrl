package com.gazectrl.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal class CalibrationStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "gaze-calibration.json"))

    fun load(): CalibrationProfile? {
        return try {
            val data = JSONObject(String(file.readFully(), Charsets.UTF_8))
            if (data.getInt("version") != 1) return null
            CalibrationProfile(
                data.getDouble("aspectRatio"),
                data.getJSONArray("x").weights(),
                data.getJSONArray("y").weights(),
            )
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun save(profile: CalibrationProfile): Boolean {
        val data = JSONObject()
            .put("version", 1)
            .put("aspectRatio", profile.aspectRatio)
            .put("x", JSONArray(profile.xWeights))
            .put("y", JSONArray(profile.yWeights))
        val output = try {
            file.startWrite()
        } catch (_: IOException) {
            return false
        }
        return try {
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
            true
        } catch (_: IOException) {
            file.failWrite(output)
            false
        }
    }

    private fun JSONArray.weights(): List<Double> = List(length()) { getDouble(it) }
}
