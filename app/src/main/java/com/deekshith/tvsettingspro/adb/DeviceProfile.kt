package com.deekshith.tvsettingspro.adb

/**
 * Runtime device profile detected via ADB shell getprop + pm list.
 *
 * Detection priority:
 *  1. ro.product.manufacturer == "Amazon" → FIRE_TV
 *  2. PatchWall package present           → XIAOMI_MIUI
 *  3. ro.miui.ui.version.name present     → XIAOMI_MIUI
 *  4. ro.product.manufacturer == "Xiaomi" or "MIUI" → XIAOMI_ATV
 *  5. ro.product.manufacturer == "TCL"   → TCL
 *  6. ro.product.manufacturer == "Sony"  → SONY
 *  7. ro.product.manufacturer == "Hisense" → HISENSE
 *  8. fallback                            → GENERIC_ATV
 */
data class DeviceProfile(
    val brand: Brand,
    val manufacturer: String,
    val model: String,
    val productName: String,
    val androidVersion: Int,     // SDK_INT equivalent from getprop
    val miuiVersion: String?,    // non-null on MIUI/HyperOS builds
    val fireosBuild: String?     // non-null on Amazon devices
) {
    enum class Brand {
        FIRE_TV,
        XIAOMI_MIUI,  // MIUI for TV / HyperOS TV
        XIAOMI_ATV,   // Xiaomi device running stock Android TV
        TCL,
        SONY,
        HISENSE,
        GENERIC_ATV
    }

    val isFireTv  get() = brand == Brand.FIRE_TV
    val isXiaomi  get() = brand == Brand.XIAOMI_MIUI || brand == Brand.XIAOMI_ATV
    val isMiuiTv  get() = brand == Brand.XIAOMI_MIUI
    val hasPatchwall get() = isMiuiTv

    companion object {
        /** Run after ADB connection is established. Blocking. */
        fun detect(shell: AdbShell): DeviceProfile {
            fun prop(key: String) = try { shell.getprop(key) } catch (_: Exception) { "" }

            val manufacturer = prop("ro.product.manufacturer")
            val brand        = prop("ro.product.brand")
            val model        = prop("ro.product.model")
            val productName  = prop("ro.product.name")
            val sdkStr       = prop("ro.build.version.sdk")
            val sdk          = sdkStr.toIntOrNull() ?: 0
            val miuiVersion  = prop("ro.miui.ui.version.name").takeIf { it.isNotBlank() }
            val fireosBuild  = prop("ro.build.version.name").takeIf {
                manufacturer.equals("Amazon", ignoreCase = true)
            }

            // Check if PatchWall is installed (most reliable Xiaomi MIUI TV indicator)
            val hasPatchwall = try {
                shell.exec("pm list packages com.mitv.tvhome.atv").contains("com.mitv.tvhome.atv")
            } catch (_: Exception) { false }

            val detectedBrand = when {
                manufacturer.equals("Amazon", ignoreCase = true) -> Brand.FIRE_TV
                hasPatchwall                                      -> Brand.XIAOMI_MIUI
                miuiVersion != null                               -> Brand.XIAOMI_MIUI
                manufacturer.equals("Xiaomi", ignoreCase = true) ||
                brand.equals("Xiaomi", ignoreCase = true) ||
                manufacturer.equals("MIUI",   ignoreCase = true) -> Brand.XIAOMI_ATV
                manufacturer.equals("TCL",   ignoreCase = true)  -> Brand.TCL
                manufacturer.equals("Sony",  ignoreCase = true)  -> Brand.SONY
                manufacturer.equals("Hisense", ignoreCase = true)-> Brand.HISENSE
                else -> Brand.GENERIC_ATV
            }

            return DeviceProfile(
                brand          = detectedBrand,
                manufacturer   = manufacturer,
                model          = model,
                productName    = productName,
                androidVersion = sdk,
                miuiVersion    = miuiVersion,
                fireosBuild    = fireosBuild
            )
        }
    }
}
