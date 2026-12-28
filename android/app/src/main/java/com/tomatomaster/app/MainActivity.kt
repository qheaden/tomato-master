package com.tomatomaster.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Tomato = Color(0xFFE45A46)
private val Ink = Color(0xFF292522)
private val Muted = Color(0xFFAAA39B)
private val Canvas = Color(0xFF171615)
private val Card = Color(0xFF242220)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Tomato,
                background = Canvas,
                surface = Card,
                onPrimary = Color.White,
                onBackground = Color(0xFFF6F1EB),
                onSurface = Color(0xFFF6F1EB),
            )) {
                TomatoMasterScreen()
            }
        }
    }
}

@Composable
private fun TomatoMasterScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(Tomato, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("T", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text(
                    "TOMATO MASTER",
                    modifier = Modifier.padding(start = 12.dp),
                    color = Color(0xFFF6F1EB),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                )
                Spacer(Modifier.weight(1f))
                Text("OFFLINE", color = Muted, fontSize = 11.sp, letterSpacing = 1.sp)
            }

            Spacer(Modifier.height(32.dp))
            Text("A little focus\ngoes a long way.", color = Color(0xFFF6F1EB),
                fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Make room for what matters, one session at a time.",
                color = Muted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(36.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Card, RoundedCornerShape(24.dp))
                    .padding(vertical = 30.dp, horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .background(Color(0xFF322522), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("🍅", fontSize = 42.sp)
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("Ready when you are", color = Color(0xFFF6F1EB),
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(7.dp))
                    Text("Your focus timer and lists live right here on your device.",
                        color = Muted, fontSize = 13.sp, lineHeight = 19.sp,
                        textAlign = TextAlign.Center)
                }
            }

            Spacer(Modifier.height(28.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                FeatureLabel(title = "FOCUS", detail = "Work sessions")
                FeatureLabel(title = "RESET", detail = "Mindful breaks")
                FeatureLabel(title = "GROW", detail = "Small steps")
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "A calmer way to get things done.",
                modifier = Modifier.padding(bottom = 8.dp),
                color = Muted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun FeatureLabel(title: String, detail: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Tomato, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp)
        Spacer(Modifier.height(5.dp))
        Text(detail, color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}
