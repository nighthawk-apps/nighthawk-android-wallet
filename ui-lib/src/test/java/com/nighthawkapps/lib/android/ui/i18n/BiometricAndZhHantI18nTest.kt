package com.nighthawkapps.lib.android.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BiometricAndZhHantI18nTest {
    private val mainRoot =
        listOf(File("src/main"), File("ui-lib/src/main")).first(File::isDirectory)

    @Test
    fun noLocaleShipsTheEnglishBiometricPrompt() {
        val english = "Authenticate to proceed"
        val defaultStrings = parse(File(mainRoot, "res/ui/restore/values/strings.xml"))
        assertEquals(english, defaultStrings["biometric_backup_phrase_title"])

        val localeFiles = localeStringFiles()
        assertEquals(37, localeFiles.size)

        val missingOrEnglish =
            localeFiles.mapNotNull { file ->
                val locale = file.parentFile?.name
                val value = parse(file)["biometric_backup_phrase_title"]
                when {
                    value.isNullOrBlank() -> "$locale/biometric_backup_phrase_title missing"
                    value == english -> "$locale/biometric_backup_phrase_title still English: $value"
                    else -> null
                }
            }
        assertEquals(emptyList<String>(), missingOrEnglish)

        val urdu = parse(File(mainRoot, "res-i18n/values-ur/strings.xml"))
        assertEquals("آگے بڑھنے کے لیے تصدیق کریں", urdu["biometric_backup_phrase_title"])
        val german = parse(File(mainRoot, "res-i18n/values-de/strings.xml"))
        assertEquals("Zum Fortfahren authentifizieren", german["biometric_backup_phrase_title"])
    }

    @Test
    fun noLocaleShipsEnglishBiometricSettingsCopy() {
        val defaultStrings = parse(File(mainRoot, "res/ui/restore/values/strings.xml"))
        val localeFiles = localeStringFiles()
        assertEquals(37, localeFiles.size)

        val missingOrEnglish =
            localeFiles.flatMap { file ->
                val strings = parse(file)
                val locale = file.parentFile?.name
                BIOMETRIC_TRANSLATED_KEYS.mapNotNull { key ->
                    val english = defaultStrings[key]
                    val value = strings[key]
                    when {
                        english.isNullOrBlank() -> "values/$key missing from default strings"
                        value.isNullOrBlank() -> "$locale/$key missing"
                        value == english -> "$locale/$key still English: $value"
                        else -> null
                    }
                }
            }
        assertEquals(emptyList<String>(), missingOrEnglish)

        val bulgarian = parse(File(mainRoot, "res-i18n/values-bg/strings.xml"))
        assertEquals("Включване на Face ID/Touch ID", bulgarian["enable_face_id_touch_id"])
        assertEquals("Задаване/промяна на PIN код и биометрия", bulgarian["ns_security_text"])
        val urdu = parse(File(mainRoot, "res-i18n/values-ur/strings.xml"))
        assertEquals("Face ID/Touch ID فعال کریں", urdu["enable_face_id_touch_id"])
        val german = parse(File(mainRoot, "res-i18n/values-de/strings.xml"))
        assertEquals("Face ID/Touch ID aktivieren", german["enable_face_id_touch_id"])
    }

    @Test
    fun traditionalChinesePackExistsWithTraditionalCopy() {
        val pack = zhHantPack()
        assertTrue("zh-Hant pack missing under res-i18n", pack.isFile)

        val simplified = parse(File(mainRoot, "res-i18n/values-zh-rCN/strings.xml"))
        val traditional = parse(pack)
        assertEquals(simplified.keys, traditional.keys)
        assertEquals("請驗證以繼續", traditional["biometric_backup_phrase_title"])
        assertEquals("設定/更改 PIN 碼和生物識別", traditional["ns_security_text"])
        assertEquals("啟用面容 ID/觸控 ID", traditional["enable_face_id_touch_id"])
        assertEquals("面容 ID 觸控 ID 錯誤", traditional["dialog_bio_metric_not_enabled_title"])
        assertEquals("啟動標籤頁", traditional["default_home_tab_section_title"])
        assertEquals("賽博龐克", traditional["theme_variant_cyberpunk"])
        assertEquals("設定", traditional["ns_settings"])
        assertEquals("錢包", traditional["ns_wallet"])
        assertEquals("網路隱私", traditional["ns_tor_network_screen_title"])
        assertEquals("進階", traditional["advanced"])
        assertNotEquals(simplified["biometric_backup_phrase_title"], traditional["biometric_backup_phrase_title"])
        assertNotEquals(simplified["ns_settings"], traditional["ns_settings"])

        val simplifiedChars =
            traditional.flatMap { (key, value) ->
                SIMPLIFIED_ONLY.filter(value::contains).map { char -> "$key contains $char: $value" }
            }
        assertEquals(emptyList<String>(), simplifiedChars)

        val simplifiedPhrases =
            listOf(
                "请验证以继续",
                "设置/更改 PIN 码和生物识别",
                "启用面容 ID/触控 ID",
                "启动标签页",
                "赛博朋克",
                "设置",
                "钱包",
                "网络隐私",
                "高级",
            )
        val leftoverPhrases =
            traditional.flatMap { (key, value) ->
                simplifiedPhrases.filter(value::contains).map { phrase -> "$key still Simplified: $phrase" }
            }
        assertEquals(emptyList<String>(), leftoverPhrases)
        assertFalse(pack.readText().contains("请验证以继续"))
        assertFalse(pack.readText().contains("启动标签页"))
    }

    private fun zhHantPack(): File {
        val candidates =
            listOf(
                File(mainRoot, "res-i18n/values-zh-rTW/strings.xml"),
                File(mainRoot, "res-i18n/values-b+zh+Hant/strings.xml"),
            )
        return candidates.firstOrNull(File::isFile) ?: candidates.first()
    }

    private fun localeStringFiles(): List<File> =
        File(mainRoot, "res-i18n")
            .listFiles { file -> file.isDirectory && file.name.startsWith("values-") }
            ?.map { File(it, "strings.xml") }
            ?.filter(File::isFile)
            .orEmpty()
            .sortedBy { it.parentFile?.name }

    private fun parse(file: File): Map<String, String> {
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
    }

    private companion object {
        val BIOMETRIC_TRANSLATED_KEYS =
            listOf(
                "biometric_backup_phrase_title",
                "dialog_bio_metric_not_enabled_message",
                "dialog_bio_metric_not_enabled_title",
                "enable_face_id_touch_id",
                "ns_bio_auth_failed",
                "ns_bio_canceled",
                "ns_bio_failed_code",
                "ns_bio_lockout",
                "ns_bio_lockout_permanent",
                "ns_bio_negative",
                "ns_bio_no_space",
                "ns_bio_timeout",
                "ns_bio_unavailable",
                "ns_bio_user_canceled",
                "ns_bio_vendor",
                "ns_security_text",
            )
        val SIMPLIFIED_ONLY =
            listOf(
                "与",
                "个",
                "为",
                "会",
                "余",
                "关",
                "创",
                "务",
                "发",
                "块",
                "复",
                "对",
                "库",
                "应",
                "开",
                "扫",
                "择",
                "据",
                "摄",
                "数",
                "时",
                "权",
                "没",
                "点",
                "码",
                "确",
                "粘",
                "络",
                "继",
                "续",
                "网",
                "联",
                "蓝",
                "见",
                "视",
                "认",
                "设",
                "证",
                "话",
                "该",
                "语",
                "说",
                "请",
                "账",
                "贴",
                "费",
                "软",
                "过",
                "还",
                "这",
                "选",
                "钥",
                "钱",
                "链",
                "闭",
                "隐",
                "频",
                "额",
                "麦",
                "默",
            )
    }
}
