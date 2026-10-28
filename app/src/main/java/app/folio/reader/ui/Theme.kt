package app.folio.reader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Forest=Color(0xFF365D47)
val Ink=Color(0xFF232D27)
val Sage=Color(0xFFE3EBD7)
val Cream=Color(0xFFF7F7F2)
private val light=lightColorScheme(primary=Forest,onPrimary=Color.White,primaryContainer=Sage,onPrimaryContainer=Ink,background=Cream,onBackground=Ink,surface=Color(0xFFFDFDF8),onSurface=Ink,surfaceVariant=Color(0xFFEBEEE5),onSurfaceVariant=Color(0xFF5E695E),outline=Color(0xFFBFC7BA),outlineVariant=Color(0xFFE0E5DA),secondary=Color(0xFF6E7658),onSecondary=Color.White,secondaryContainer=Color(0xFFECE8D7),onSecondaryContainer=Ink,
    surfaceContainerLowest=Color(0xFFFFFFFF),surfaceContainerLow=Color(0xFFF5F6EF),surfaceContainer=Color(0xFFEFF1E8),surfaceContainerHigh=Color(0xFFE9ECE2),surfaceContainerHighest=Color(0xFFE3E7DC))
private val dark=darkColorScheme(primary=Color(0xFFB3D0A1),onPrimary=Color(0xFF173723),primaryContainer=Color(0xFF2D4938),onPrimaryContainer=Color(0xFFDDECD1),background=Color(0xFF151C17),onBackground=Color(0xFFE5E9DF),surface=Color(0xFF1C241E),onSurface=Color(0xFFE5E9DF),surfaceVariant=Color(0xFF29332A),onSurfaceVariant=Color(0xFFBBC6B6),outline=Color(0xFF6C7868),outlineVariant=Color(0xFF354233),secondary=Color(0xFFD2D0AE),onSecondary=Color(0xFF30341F),secondaryContainer=Color(0xFF3D4131),onSecondaryContainer=Color(0xFFE8E8CE),
    surfaceContainerLowest=Color(0xFF101611),surfaceContainerLow=Color(0xFF19211B),surfaceContainer=Color(0xFF1F2821),surfaceContainerHigh=Color(0xFF29332A),surfaceContainerHighest=Color(0xFF333D34))
@Composable fun FolioTheme(theme:String, content:@Composable ()->Unit) {
    val scheme=if(theme=="dark" || theme=="system" && isSystemInDarkTheme()) dark else light
    MaterialTheme(colorScheme=scheme,typography=Typography(
        headlineLarge=TextStyle(fontFamily=FontFamily.Serif,fontSize=36.sp,lineHeight=42.sp,fontWeight=FontWeight.Normal),
        headlineMedium=TextStyle(fontFamily=FontFamily.Serif,fontSize=29.sp,lineHeight=35.sp),
        headlineSmall=TextStyle(fontFamily=FontFamily.Serif,fontSize=24.sp,lineHeight=30.sp),
        titleLarge=TextStyle(fontSize=21.sp,lineHeight=27.sp,fontWeight=FontWeight.Medium),
        titleMedium=TextStyle(fontSize=16.sp,lineHeight=22.sp,fontWeight=FontWeight.Medium),
        titleSmall=TextStyle(fontSize=14.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium),
        bodyLarge=TextStyle(fontSize=16.sp,lineHeight=25.sp),bodyMedium=TextStyle(fontSize=14.sp,lineHeight=21.sp),
        bodySmall=TextStyle(fontSize=12.sp,lineHeight=18.sp),
        labelLarge=TextStyle(fontSize=14.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium),
        labelMedium=TextStyle(fontSize=12.sp,lineHeight=18.sp,fontWeight=FontWeight.Medium),
        labelSmall=TextStyle(fontSize=11.sp,lineHeight=16.sp,fontWeight=FontWeight.Medium)
    ),content=content)
}
