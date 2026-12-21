package com.metroalarm.ui.alarm

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.metroalarm.MainActivity
import com.metroalarm.MetroAlarmApp
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.service.MetroTrackingService
import com.metroalarm.ui.theme.MetroAlarmTheme
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.contrastContentColorFor
import com.metroalarm.ui.theme.parseLineColor
import kotlin.math.roundToInt

class AlarmFullScreenActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        enableLockscreenWakeup()

        val coordinator = (application as MetroAlarmApp).container.rideCoordinator
        val reducedMotion = isReducedMotionEnabled()

        setContent {
            MetroAlarmTheme(darkTheme = true) {
                val ext = MetroTheme.extended
                val state by coordinator.state.collectAsState()
                val leg = state.snapshot?.leg ?: state.plan?.legs?.getOrNull(state.currentLegIndex)
                val targetName = leg?.targetStation?.name ?: stringResource(R.string.alarm_default_station)
                val exitAction = leg?.exitAction
                val isTransfer = exitAction is LegExitAction.Transfer
                var transferHintStuckOnLockscreen by remember { mutableStateOf(false) }

                // Блокируем случайное закрытие будильника кнопкой «Назад».
                BackHandler(enabled = !transferHintStuckOnLockscreen) { /* требуется явный выбор */ }

                val currentLineColor = leg?.let { parseLineColor(it.line.colorHex) } ?: ext.alarmAccent
                val targetLineColor = if (exitAction is LegExitAction.Transfer) {
                    parseLineColor(exitAction.targetLine.colorHex)
                } else null

                val pulseScale: Float
                val pulseAlpha: Float
                if (!reducedMotion) {
                    val inf = rememberInfiniteTransition(label = "alarm_pulse")
                    val s by inf.animateFloat(
                        initialValue = 1.0f,
                        targetValue = 1.45f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1200),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "pulse_scale"
                    )
                    val a by inf.animateFloat(
                        initialValue = 0.45f,
                        targetValue = 0.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1200),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "pulse_alpha"
                    )
                    pulseScale = s
                    pulseAlpha = a
                } else {
                    pulseScale = 1.0f
                    pulseAlpha = 0.25f
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ext.alarmBackground)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Верхний блок: кнопка открытия маршрута и пульсирующая иконка
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { navigateToMainActivity(finishAfter = true) }
                        ) {
                            Icon(
                                Icons.Default.Map,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.alarm_open_route),
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Box(
                        modifier = Modifier.size(92.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .scale(pulseScale)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(targetLineColor ?: ext.alarmAccent)
                        )
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background((targetLineColor ?: ext.alarmAccent).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Alarm,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = stringResource(
                            if (isTransfer) R.string.alarm_header_transfer else R.string.alarm_header_exit
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = ext.alarmAccent,
                        fontWeight = FontWeight.Bold
                    )

                    if (leg != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LineNumberPill(number = leg.line.number, color = currentLineColor)
                            if (exitAction is LegExitAction.Transfer && targetLineColor != null) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                                LineNumberPill(number = exitAction.targetLine.number, color = targetLineColor)
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = targetName,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(14.dp))

                    when (exitAction) {
                        is LegExitAction.Transfer -> {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = Color.White.copy(alpha = 0.08f)
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    (targetLineColor ?: ext.alarmAccent).copy(alpha = 0.55f)
                                ),
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.alarm_transfer_line,
                                            exitAction.targetLine.number,
                                            exitAction.targetLine.name
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.alarm_transfer_station,
                                            exitAction.targetStation.name
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.88f)
                                    )
                                    exitAction.recommendedCarHint?.let { hint ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Train,
                                                contentDescription = null,
                                                tint = ext.alarmAccent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.alarm_transfer_car_hint, hint),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.DirectionsWalk,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.alarm_transfer_walk,
                                                (exitAction.walkSec / 60).coerceAtLeast(1)
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.8f)
                                        )
                                    }
                                    state.plan?.destination?.name?.let { finalName ->
                                        Text(
                                            text = "Конечная маршрута: $finalName",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                }
                            }
                        }

                        LegExitAction.FinalDestination -> {
                            Text(
                                text = stringResource(R.string.alarm_final_point),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center
                            )
                            state.plan?.let { plan ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.alarm_final_route,
                                        plan.origin.name,
                                        targetName
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.68f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        null -> Unit
                    }

                    // Свободное пространство смещает кнопки в нижнюю треть экрана (зона большого пальца).
                    Spacer(Modifier.weight(1f))

                    if (transferHintStuckOnLockscreen) {
                        Text(
                            text = "Будильник выключен. Перейдите на следующую линию и нажмите «Готово».",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.success,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        Surface(
                            onClick = { finish() },
                            color = ext.alarmButtonContainer,
                            contentColor = ext.alarmButtonContent,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(R.string.action_done),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        val confirmLabel = stringResource(
                            if (isTransfer) R.string.alarm_button_transfer else R.string.alarm_button_exit
                        )
                        val swipeHint = stringResource(
                            if (isTransfer) R.string.alarm_swipe_hint_transfer else R.string.alarm_swipe_hint_exit
                        )

                        SwipeToConfirmAlarmBar(
                            label = swipeHint,
                            accessibilityLabel = confirmLabel,
                            containerColor = ext.alarmButtonContainer,
                            contentColor = ext.alarmButtonContent,
                            onConfirmed = {
                                coordinator.dismissAlarmAndAcknowledge()
                                if (isTransfer) {
                                    navigateToMainActivity(
                                        finishAfter = true,
                                        onCancelledLocked = { transferHintStuckOnLockscreen = true }
                                    )
                                } else {
                                    MetroTrackingService.stop(this@AlarmFullScreenActivity)
                                    navigateToMainActivity(finishAfter = true)
                                }
                            }
                        )

                        Spacer(Modifier.height(24.dp))

                        OutlinedButton(
                            onClick = {
                                coordinator.snoozeAlarm(15)
                                finish()
                            },
                            border = BorderStroke(1.5.dp, ext.alarmSecondaryBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(R.string.alarm_button_snooze),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.alarm_button_snooze_subtitle),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    private fun navigateToMainActivity(
        finishAfter: Boolean,
        onCancelledLocked: (() -> Unit)? = null
    ) {
        val openMain = {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_ACTIVE_RIDE)
            }
            startActivity(intent)
            if (finishAfter) finish()
        }

        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && km.isKeyguardLocked) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        openMain()
                    }

                    override fun onDismissCancelled() {
                        if (onCancelledLocked != null) {
                            runOnUiThread { onCancelledLocked() }
                        } else if (finishAfter) {
                            finish()
                        }
                    }

                    override fun onDismissError() {
                        if (onCancelledLocked != null) {
                            runOnUiThread { onCancelledLocked() }
                        } else if (finishAfter) {
                            finish()
                        }
                    }
                }
            )
        } else {
            openMain()
        }
    }

    private fun enableLockscreenWakeup() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    private fun isReducedMotionEnabled(): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return scale == 0f
    }
}

@Composable
private fun LineNumberPill(number: String, color: Color) {
    val contentColor = contrastContentColorFor(color)
    Surface(
        color = color,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = "Л$number",
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SwipeToConfirmAlarmBar(
    label: String,
    accessibilityLabel: String,
    containerColor: Color,
    contentColor: Color,
    onConfirmed: () -> Unit
) {
    val density = LocalDensity.current
    val thumbSize = 60.dp
    val barHeight = 72.dp
    val pad = 6.dp
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(36.dp))
            .background(containerColor.copy(alpha = 0.28f))
            .semantics {
                role = Role.Button
                contentDescription = accessibilityLabel
                onClick(label = accessibilityLabel) {
                    onConfirmed()
                    true
                }
            }
            .padding(pad),
        contentAlignment = Alignment.CenterStart
    ) {
        val maxOffsetPx = with(density) {
            (maxWidth - thumbSize - pad * 2).toPx().coerceAtLeast(1f)
        }
        val progress = (dragOffsetPx / maxOffsetPx).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(thumbSize),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = Color.White.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 52.dp, end = 12.dp)
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(dragOffsetPx.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(containerColor)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragOffsetPx = (dragOffsetPx + delta).coerceIn(0f, maxOffsetPx)
                    },
                    onDragStopped = {
                        if (dragOffsetPx >= maxOffsetPx * 0.72f) {
                            onConfirmed()
                        } else {
                            dragOffsetPx = 0f
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (progress > 0.7f) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
