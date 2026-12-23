package com.okulyonetim.optikokuyucu.ui.theme

import androidx.compose.ui.unit.dp

/** Boşluk merdiveni (4dp ızgarası). Yeni ekranlarda sabit dp yerine bunlar kullanılır. */
object OptikSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp

    /** Ekran kenarı ile içerik arası; her sayfada aynıdır. */
    val page = 16.dp

    /** Tek yaprak gibi duran liste satırlarının arası. */
    val segment = 2.dp
}

/** Çizgi kalınlıkları. Yüzeyler tonla ayrıldığından çizgi yalnız odak ve ayraç için kullanılır. */
object OptikBorder {
    val hairline = 1.dp
    val regular = 1.5.dp
    val strong = 2.dp
}
