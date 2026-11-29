package vn.smarthome

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import vn.smarthome.data.cuktech.CongSacId
import vn.smarthome.data.cuktech.CuktechState
import vn.smarthome.ui.screens.CamBienScreen
import vn.smarthome.ui.theme.SmartHomeTheme

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1006dp-h601dp-land-tvdpi")
class CamBienCuktechUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun hien_thi_nhan_dien_thiet_bi_va_gui_lenh_dat_xoa_alias_tu_hop_thoai() {
        val state = CuktechState.gop(
            CuktechState(),
            "cuktech/charger/c1/state",
            """
            {
              "port": "C1",
              "connected": true,
              "device": "iPhone Plus / Pro / Pro Max",
              "autoDetected": "iPhone Plus / Pro / Pro Max",
              "stage": "Sạc nhanh",
              "power": 26.45,
              "peakPower": 26.82,
              "voltage": 9.02,
              "current": 2.93,
              "protocol": "PD",
              "confidence": "high",
              "durationSec": 142
            }
            """.trimIndent(),
        )

        val gui = mutableListOf<Pair<CongSacId, String?>>()

        rule.setContent {
            SmartHomeTheme {
                CamBienScreen(
                    cuktech = state,
                    onDatAlias = { cong, alias -> gui += cong to alias },
                    onBack = {},
                )
            }
        }

        // Hien thi ten thiet bi va giai doan sac ngay tren the cong C1
        rule.onNodeWithText("iPhone Plus / Pro / Pro Max").assertIsDisplayed()
        rule.onNodeWithText("Sạc nhanh").assertIsDisplayed()

        // Mo hop thoai doi ten cong C1 -> chon chip goi y -> Luu ten
        rule.onNodeWithContentDescription("Đổi tên cổng C1").performClick()
        rule.onNodeWithText("Đặt tên cổng C1").assertIsDisplayed()
        rule.onNodeWithText("iPhone 16 Plus").performClick()
        rule.onNodeWithText("Lưu tên").performClick()

        assertEquals(listOf(CongSacId.C1 to "iPhone 16 Plus"), gui)

        // Mo lai hop thoai -> bam Dung tu dong (gui clearAlias = null)
        rule.onNodeWithContentDescription("Đổi tên cổng C1").performClick()
        rule.onNodeWithText("Dùng tự động").performClick()

        assertEquals(listOf(CongSacId.C1 to "iPhone 16 Plus", CongSacId.C1 to null), gui)
    }
}
