package com.samodern.android

import java.io.File

data class ValidationResult(
    val isValid: Boolean,
    val missing: List<String>,
    val found: List<String>
)

object DataValidator {
    /**
     * Pencarian child case-insensitive karena nama file data PC 1.0 sering berbeda huruf besar/kecil.
     */
    fun findChildIgnoreCase(dir: File, name: String): File? {
        val children = dir.listFiles() ?: return null
        return children.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    fun validate(rootDir: File): ValidationResult {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return ValidationResult(
                isValid = false,
                missing = listOf("models/gta3.img", "data/gta.dat", "audio/"),
                found = emptyList()
            )
        }

        val missing = mutableListOf<String>()
        val found = mutableListOf<String>()

        val modelsDir = findChildIgnoreCase(rootDir, "models")
        val gta3 = modelsDir?.takeIf { it.isDirectory }?.let { findChildIgnoreCase(it, "gta3.img") }
        if (gta3 != null && gta3.isFile) {
            found += "models/gta3.img"
        } else {
            missing += "models/gta3.img"
        }

        val dataDir = findChildIgnoreCase(rootDir, "data")
        val gtaDat = dataDir?.takeIf { it.isDirectory }?.let { findChildIgnoreCase(it, "gta.dat") }
        if (gtaDat != null && gtaDat.isFile) {
            found += "data/gta.dat"
        } else {
            missing += "data/gta.dat"
        }

        val audioDir = findChildIgnoreCase(rootDir, "audio")
        if (audioDir != null && audioDir.isDirectory) {
            found += "audio/"
        } else {
            missing += "audio/"
        }

        return ValidationResult(
            isValid = missing.isEmpty(),
            missing = missing,
            found = found
        )
    }
}
