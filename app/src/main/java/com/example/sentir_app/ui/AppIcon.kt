package com.example.sentir_app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s=size.minDimension
        drawRoundRect(Color(0xFF83DAD3),cornerRadius=CornerRadius(s*.25f))
        drawLine(Color(0xFF142B43),Offset(s*.25f,s*.5f),Offset(s*.75f,s*.5f),s*.15f)
        drawLine(Color(0xFF142B43),Offset(s*.5f,s*.25f),Offset(s*.5f,s*.75f),s*.15f)
    }
}
@Composable
fun AppIcon(index: Int, modifier: Modifier = Modifier) {
    val color=LocalContentColor.current
    Canvas(modifier) {
        val s=size.minDimension; val stroke=Stroke(s*.075f)
        when(index) {
            0 -> for(i in 0..2) {
                val y=s*(.2f+i*.3f)
                drawCircle(color,s*.045f,Offset(s*.12f,y))
                drawLine(color,Offset(s*.3f,y),Offset(s*.9f,y),s*.075f)
            }
            1 -> {
                val path=Path().apply { moveTo(s*.1f,s*.2f); lineTo(s*.35f,s*.1f); lineTo(s*.65f,s*.25f); lineTo(s*.9f,s*.1f); lineTo(s*.9f,s*.8f); lineTo(s*.65f,s*.9f); lineTo(s*.35f,s*.75f); lineTo(s*.1f,s*.9f); close() }
                drawPath(path,color,style=stroke)
                drawLine(color,Offset(s*.35f,s*.1f),Offset(s*.35f,s*.75f),s*.05f)
                drawLine(color,Offset(s*.65f,s*.25f),Offset(s*.65f,s*.9f),s*.05f)
            }
            2 -> {
                val path=Path().apply { moveTo(s*.5f,s*.08f); lineTo(s*.95f,s*.9f); lineTo(s*.05f,s*.9f); close() }
                drawPath(path,color,style=stroke)
                drawLine(color,Offset(s*.5f,s*.35f),Offset(s*.5f,s*.6f),s*.075f)
                drawCircle(color,s*.045f,Offset(s*.5f,s*.75f))
            }
            else -> {
                drawCircle(color,s*.16f,Offset(s*.5f,s*.25f),style=stroke)
                drawArc(color,180f,180f,false,Offset(s*.15f,s*.5f),Size(s*.7f,s*.7f),style=stroke)
            }
        }
    }
}
