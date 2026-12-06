package me.atri.utils

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

object FileUtils {

    fun Context.saveAtriAvatar(source: Uri): String? =
        saveImage(source, filesDir.resolve("atri"), "avatar_")

    fun Context.clearAtriAvatarImages() {
        val targetDir = filesDir.resolve("atri")
        if (targetDir.exists()) {
            targetDir.listFiles()?.filter { it.name.startsWith("avatar_") }?.forEach { it.delete() }
        }
    }

    fun Context.saveBackgroundImage(source: Uri): String? =
        saveImage(source, filesDir.resolve("background"), "bg_")

    private fun Context.saveImage(source: Uri, targetDir: File, prefix: String): String? {
        targetDir.mkdirs()
        val previousFiles = targetDir.listFiles { file -> file.name.startsWith(prefix) }.orEmpty()
        val targetFile = targetDir.resolve("$prefix${UUID.randomUUID()}.jpg")
        return runCatching {
            contentResolver.openInputStream(source)?.use { input ->
                val copied = targetFile.outputStream().use { output -> input.copyTo(output) }
                check(copied > 0) { "图片文件为空" }
            } ?: error("无法读取图片文件")
            previousFiles.forEach { it.delete() }
            targetFile.absolutePath
        }.getOrElse {
            targetFile.delete()
            null
        }
    }

    fun Context.clearBackgroundImages() {
        val targetDir = filesDir.resolve("background")
        if (targetDir.exists()) {
            targetDir.listFiles()?.filter { it.name.startsWith("bg_") }?.forEach { it.delete() }
        }
    }
}
