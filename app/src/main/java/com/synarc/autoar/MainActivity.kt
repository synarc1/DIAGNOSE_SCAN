package com.synarc.autoar
import androidx.compose.runtime.Composable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                AutoARHome()
            }
        }
    }
}

@Composable
fun AutoARHome() {
    val background = Color(0xFF101820)
    val accent = Color(0xFF42D6A4)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "AutoAR",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = "SYNARC SOLUTIONS",
                fontSize = 12.sp,
                color = accent,
                letterSpacing = 3.sp
            )

            Text(
                text = "Vehicle Intelligence & AR Diagnostics",
                color = Color.LightGray,
                fontSize = 16.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            DiagnosticCard(
                title = "OBD-II CONNECTION",
                description = "Connect your vehicle diagnostic adapter",
                button = "Connect OBD2",
                accent = accent
            )

            DiagnosticCard(
                title = "VEHICLE PROFILE",
                description = "Select your vehicle, engine and specifications",
                button = "Select Vehicle",
                accent = accent
            )

            DiagnosticCard(
                title = "LIVE DIAGNOSTICS",
                description = "View engine parameters and fault codes",
                button = "View Diagnostics",
                accent = accent
            )

            DiagnosticCard(
                title = "AR ENGINE SCANNER",
                description = "Locate sensors and visualise live readings",
                button = "Open AR Scanner",
                accent = accent
            )

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "AUTOAR  |  VERSION 1.0",
                color = Color.Gray,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
fun DiagnosticCard(
    title: String,
    description: String,
    button: String,
    accent: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF1D2935)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )

            Text(
                text = description,
                color = Color.LightGray,
                fontSize = 13.sp
            )

            Button(
                onClick = { },
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color(0xFF101820)
                )
            ) {
                Text(button)
            }
        }
    }
}
