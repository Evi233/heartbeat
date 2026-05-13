package com.example.heartrate

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pink = Color(0xFFE91E63)
private val DarkPink = Color(0xFFC2185B)
private val LightPink = Color(0xFFF8BBD0)
private val Green = Color(0xFF4CAF50)
private val Orange = Color(0xFFFF9800)
private val DarkBg = Color(0xFF121212)
private val CardBg = Color(0xFF1E1E1E)
private val SurfaceBg = Color(0xFF2C2C2C)

@Composable
fun HeartRateScreen(
    ble: HeartRateBleManager,
    server: ServerConnection,
    onRequestPerms: () -> Unit
) {
    val bleState by ble.state.collectAsState()
    val hr by ble.heartRate.collectAsState()
    val device by ble.deviceName.collectAsState()
    val srvState by server.state.collectAsState()
    var address by remember { mutableStateOf("60.205.104.89:8017") }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (hr > 0) (60_000 / hr.coerceAtLeast(30)) else 800,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heartbeat"
    )

    Surface(modifier = Modifier.fillMaxSize(), color = DarkBg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Heart Rate Live", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Pink)

            // ---- heart rate circle ----
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .scale(if (hr > 0) scale else 1f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(listOf(Pink, DarkPink))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (hr > 0) "$hr" else "--", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("BPM", fontSize = 18.sp, color = LightPink)
                }
            }

            Spacer(Modifier.height(4.dp))

            // ---- bluetooth card ----
            StatusCard(
                icon = Icons.Default.Bluetooth,
                title = "Bluetooth",
                subtitle = when (bleState) {
                    BleState.Disconnected -> "Not connected"
                    BleState.Scanning -> "Scanning..."
                    BleState.Connecting -> "Connecting..."
                    BleState.Connected -> device
                },
                state = bleState.name,
                stateColor = when (bleState) {
                    BleState.Connected -> Green
                    BleState.Scanning, BleState.Connecting -> Orange
                    else -> Color.Gray
                }
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        if (bleState == BleState.Disconnected) onRequestPerms() else ble.disconnect()
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (bleState == BleState.Disconnected) Pink else SurfaceBg
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        if (bleState == BleState.Disconnected) Icons.Default.BluetoothSearching else Icons.Default.BluetoothDisabled,
                        null, modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (bleState == BleState.Disconnected) "Scan" else "Disconnect")
                }
            }

            // ---- server card ----
            StatusCard(
                icon = Icons.Default.Cloud,
                title = "Server",
                subtitle = address,
                state = srvState.name,
                stateColor = when (srvState) {
                    ServerState.Connected -> Green
                    ServerState.Connecting -> Orange
                    else -> Color.Gray
                }
            )

            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Server address", color = Color.Gray) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Pink,
                    unfocusedBorderColor = SurfaceBg,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Pink
                ),
                shape = RoundedCornerShape(12.dp)
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { server.connect(address) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                    shape = RoundedCornerShape(12.dp),
                    enabled = srvState == ServerState.Disconnected
                ) {
                    Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Connect")
                }
                Button(
                    onClick = { server.disconnect() },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB00020)),
                    shape = RoundedCornerShape(12.dp),
                    enabled = srvState != ServerState.Disconnected
                ) {
                    Icon(Icons.Default.CloudOff, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Disconnect")
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    state: String,
    stateColor: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Pink, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(subtitle, color = Color.Gray, fontSize = 13.sp)
                }
            }
            Text(state, color = stateColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
