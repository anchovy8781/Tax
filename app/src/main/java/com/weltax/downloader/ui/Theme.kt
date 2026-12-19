package com.weltax.downloader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 군청색 바탕에 흰 글자, 신호 노랑 하나. 웹 판과 같은 팔레트다.
 * 흰색 on 군청 ≈ 8.9:1, 노랑 on 군청 ≈ 8:1, 짙은 남색 on 노랑 ≈ 11:1 로 모두 AAA 이상.
 */
object Wx {
    val Ultramarine = Color(0xFF2230E0)
    val Yellow = Color(0xFFFFE14D)
    val Ink = Color(0xFF0B1180)
    val White = Color(0xFFFFFFFF)
    val Soft = Color(0xFFD3D7FF)
    val Deep = Color(0xFF1B26B8)
    val Hairline = Color(0x73FFFFFF)
    val Error = Color(0xFFFFD2C9)
}

object WxType {
    private val Family = FontFamily.SansSerif

    val Wordmark = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Black, fontSize = 72.sp,
        lineHeight = 70.sp, letterSpacing = (-3).sp, color = Wx.White,
    )
    val Title = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Bold, fontSize = 22.sp,
        lineHeight = 29.sp, color = Wx.White,
    )
    val Headline = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Black, fontSize = 36.sp,
        lineHeight = 42.sp, letterSpacing = (-0.5).sp, color = Wx.White,
    )
    val Body = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Normal, fontSize = 16.sp,
        lineHeight = 24.sp, color = Wx.White,
    )
    val Small = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Normal, fontSize = 13.sp,
        lineHeight = 20.sp, color = Wx.Soft,
    )
    val Label = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        lineHeight = 22.sp, color = Wx.White,
    )
    val Input = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Medium, fontSize = 19.sp,
        lineHeight = 26.sp, color = Wx.White,
    )
    val Button = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Bold, fontSize = 17.sp,
        lineHeight = 24.sp, color = Wx.Ink,
    )
    val Percent = TextStyle(
        fontFamily = Family, fontWeight = FontWeight.Black, fontSize = 64.sp,
        lineHeight = 64.sp, letterSpacing = (-2).sp, color = Wx.Yellow,
    )
}
