package app.jarscan.ocr

import androidx.annotation.StringRes
import app.jarscan.R

/**
 * Languages JarScan can read.
 *
 * [mlKit] languages are covered by the bundled ML Kit Latin model, which is the most accurate
 * engine we ship. Everything else needs a Tesseract language pack, and [bundled] packs travel
 * inside the APK so they work on first launch with no network at all.
 */
enum class OcrLanguage(
    val code: String,
    @StringRes val displayName: Int,
    val mlKit: Boolean,
    val bundled: Boolean,
    val approxSizeMb: String
) {
    ENG("eng", R.string.lang_english, mlKit = true, bundled = true, approxSizeMb = "4.0"),
    FAS("fas", R.string.lang_persian, mlKit = false, bundled = true, approxSizeMb = "0.4"),
    ARA("ara", R.string.lang_arabic, mlKit = false, bundled = true, approxSizeMb = "1.4"),
    DEU("deu", R.string.lang_german, mlKit = true, bundled = false, approxSizeMb = "2.8"),
    FRA("fra", R.string.lang_french, mlKit = true, bundled = false, approxSizeMb = "2.8"),
    SPA("spa", R.string.lang_spanish, mlKit = true, bundled = false, approxSizeMb = "2.6"),
    ITA("ita", R.string.lang_italian, mlKit = true, bundled = false, approxSizeMb = "2.6"),
    POR("por", R.string.lang_portuguese, mlKit = true, bundled = false, approxSizeMb = "2.4"),
    TUR("tur", R.string.lang_turkish, mlKit = true, bundled = false, approxSizeMb = "2.6"),
    POL("pol", R.string.lang_polish, mlKit = true, bundled = false, approxSizeMb = "3.0"),
    NLD("nld", R.string.lang_dutch, mlKit = true, bundled = false, approxSizeMb = "3.0"),
    CES("ces", R.string.lang_czech, mlKit = true, bundled = false, approxSizeMb = "3.0"),
    SWE("swe", R.string.lang_swedish, mlKit = true, bundled = false, approxSizeMb = "2.6"),
    VIE("vie", R.string.lang_vietnamese, mlKit = true, bundled = false, approxSizeMb = "2.2"),
    RUS("rus", R.string.lang_russian, mlKit = false, bundled = false, approxSizeMb = "3.6"),
    UKR("ukr", R.string.lang_ukrainian, mlKit = false, bundled = false, approxSizeMb = "3.2"),
    ELL("ell", R.string.lang_greek, mlKit = false, bundled = false, approxSizeMb = "1.9"),
    HEB("heb", R.string.lang_hebrew, mlKit = false, bundled = false, approxSizeMb = "1.6"),
    HIN("hin", R.string.lang_hindi, mlKit = false, bundled = false, approxSizeMb = "1.9"),
    THA("tha", R.string.lang_thai, mlKit = false, bundled = false, approxSizeMb = "1.4"),
    CHI_SIM("chi_sim", R.string.lang_chinese, mlKit = false, bundled = false, approxSizeMb = "2.4"),
    JPN("jpn", R.string.lang_japanese, mlKit = false, bundled = false, approxSizeMb = "2.3"),
    KOR("kor", R.string.lang_korean, mlKit = false, bundled = false, approxSizeMb = "2.6");

    val trainedDataFileName: String get() = "$code.traineddata"

    /** tessdata_fast models: small and quick, which is what a phone wants. */
    val downloadUrl: String
        get() = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/$trainedDataFileName"

    companion object {
        fun fromCode(code: String): OcrLanguage? = entries.firstOrNull { it.code == code }
    }
}
