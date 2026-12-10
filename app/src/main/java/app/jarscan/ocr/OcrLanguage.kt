package app.jarscan.ocr

import androidx.annotation.StringRes
import app.jarscan.R

/**
 * Languages JarScan can read.
 *
 * [mlKit] languages are covered by the bundled ML Kit Latin model, which is the most accurate
 * engine we ship. Everything else needs a Tesseract language pack, and [bundled] packs travel
 * inside the APK so they work on first launch with no network at all.
 *
 * Extra packs are downloaded from `tessdata_best` (the most accurate models Tesseract publishes).
 * The three bundled packs are a size/accuracy compromise: Persian is the "best" model because it
 * is both small and the language this app is used for most, English and Arabic use the "fast"
 * models because ML Kit already covers English and the accurate Arabic model is 12 MB.
 */
enum class OcrLanguage(
    val code: String,
    @StringRes val displayName: Int,
    val mlKit: Boolean,
    val bundled: Boolean,
    val approxSizeMb: String
) {
    ENG("eng", R.string.lang_english, mlKit = true, bundled = true, approxSizeMb = "4.0"),
    FAS("fas", R.string.lang_persian, mlKit = false, bundled = true, approxSizeMb = "3.2"),
    ARA("ara", R.string.lang_arabic, mlKit = false, bundled = true, approxSizeMb = "1.4"),
    DEU("deu", R.string.lang_german, mlKit = true, bundled = false, approxSizeMb = "8.2"),
    FRA("fra", R.string.lang_french, mlKit = true, bundled = false, approxSizeMb = "3.8"),
    SPA("spa", R.string.lang_spanish, mlKit = true, bundled = false, approxSizeMb = "12.9"),
    ITA("ita", R.string.lang_italian, mlKit = true, bundled = false, approxSizeMb = "8.5"),
    POR("por", R.string.lang_portuguese, mlKit = true, bundled = false, approxSizeMb = "7.8"),
    TUR("tur", R.string.lang_turkish, mlKit = true, bundled = false, approxSizeMb = "7.1"),
    POL("pol", R.string.lang_polish, mlKit = true, bundled = false, approxSizeMb = "11.4"),
    NLD("nld", R.string.lang_dutch, mlKit = true, bundled = false, approxSizeMb = "8.5"),
    CES("ces", R.string.lang_czech, mlKit = true, bundled = false, approxSizeMb = "10.4"),
    SWE("swe", R.string.lang_swedish, mlKit = true, bundled = false, approxSizeMb = "13.7"),
    VIE("vie", R.string.lang_vietnamese, mlKit = true, bundled = false, approxSizeMb = "11.9"),
    RUS("rus", R.string.lang_russian, mlKit = false, bundled = false, approxSizeMb = "14.6"),
    UKR("ukr", R.string.lang_ukrainian, mlKit = false, bundled = false, approxSizeMb = "10.4"),
    ELL("ell", R.string.lang_greek, mlKit = false, bundled = false, approxSizeMb = "8.5"),
    HEB("heb", R.string.lang_hebrew, mlKit = false, bundled = false, approxSizeMb = "3.5"),
    HIN("hin", R.string.lang_hindi, mlKit = false, bundled = false, approxSizeMb = "11.3"),
    THA("tha", R.string.lang_thai, mlKit = false, bundled = false, approxSizeMb = "7.3"),
    CHI_SIM("chi_sim", R.string.lang_chinese, mlKit = false, bundled = false, approxSizeMb = "12.5"),
    JPN("jpn", R.string.lang_japanese, mlKit = false, bundled = false, approxSizeMb = "13.7"),
    KOR("kor", R.string.lang_korean, mlKit = false, bundled = false, approxSizeMb = "11.9");

    val trainedDataFileName: String get() = "$code.traineddata"

    /** tessdata_best: the most accurate models Tesseract publishes. */
    val downloadUrl: String
        get() = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/$trainedDataFileName"

    companion object {
        fun fromCode(code: String): OcrLanguage? = entries.firstOrNull { it.code == code }
    }
}
