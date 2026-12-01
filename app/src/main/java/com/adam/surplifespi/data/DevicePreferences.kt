package com.adam.surplifespi.data

import android.content.Context
import com.adam.surplifespi.ble.SurplifeBleProtocol

data class SavedControllerConfig(
    val savedAddress: String,
    val savedName: String,
    val pixelCount: Int,
    val colorOrder: SurplifeBleProtocol.ColorOrder,
    val icType: SurplifeBleProtocol.IcType
)

class DevicePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("surplife_spi_prefs", Context.MODE_PRIVATE)

    fun saveController(
        address: String,
        name: String,
        pixelCount: Int,
        colorOrder: SurplifeBleProtocol.ColorOrder,
        icType: SurplifeBleProtocol.IcType
    ) {
        prefs.edit()
            .putString("saved_address", address)
            .putString("saved_name", name)
            .putInt("pixel_count", pixelCount.coerceIn(1, 2048))
            .putString("color_order", colorOrder.name)
            .putString("ic_type", icType.name)
            .apply()
    }

    fun loadConfig(): SavedControllerConfig {
        val address = prefs.getString("saved_address", "") ?: ""
        val name = prefs.getString("saved_name", "Surplife BT SPI") ?: "Surplife BT SPI"
        val pixels = prefs.getInt("pixel_count", 60).coerceIn(1, 2048)
        val orderName = prefs.getString("color_order", SurplifeBleProtocol.ColorOrder.GRB.name)
        val icName = prefs.getString("ic_type", SurplifeBleProtocol.IcType.WS2812B.name)

        val order = runCatching {
            SurplifeBleProtocol.ColorOrder.valueOf(orderName ?: "GRB")
        }.getOrDefault(SurplifeBleProtocol.ColorOrder.GRB)

        val ic = runCatching {
            SurplifeBleProtocol.IcType.valueOf(icName ?: "WS2812B")
        }.getOrDefault(SurplifeBleProtocol.IcType.WS2812B)

        return SavedControllerConfig(
            savedAddress = address,
            savedName = name,
            pixelCount = pixels,
            colorOrder = order,
            icType = ic
        )
    }
}
