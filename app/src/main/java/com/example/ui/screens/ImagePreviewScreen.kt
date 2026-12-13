package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.NormalizedCropRect
import com.example.ui.theme.AuraCyan
import com.example.ui.theme.AuraViolet
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot
import kotlin.math.min

private enum class DragTarget {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE
}

@Composable
fun ImagePreviewScreen(
    bitmap: Bitmap,
    cropRect: NormalizedCropRect,
    onCropChange: (NormalizedCropRect) -> Unit,
    onRotateClick: () -> Unit,
    onResetCropClick: () -> Unit,
    onSolveClick: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val latestCrop by rememberUpdatedState(cropRect)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.preview_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.preview_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ObsidianSurface),
                contentAlignment = Alignment.Center
            ) {
                val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val imgAspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
                val containerAspect = containerW / containerH

                val displayW: Float
                val displayH: Float
                if (imgAspect > containerAspect) {
                    displayW = containerW
                    displayH = containerW / imgAspect
                } else {
                    displayH = containerH
                    displayW = containerH * imgAspect
                }
                val offsetX = (containerW - displayW) / 2f
                val offsetY = (containerH - displayH) / 2f

                val handleHitRadius = with(LocalDensity.current) { 32.dp.toPx() }
                var activeTarget by remember { mutableStateOf<DragTarget?>(null) }

                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.cd_cropped_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("crop_overlay_canvas")
                        .pointerInput(displayW, displayH, offsetX, offsetY) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val c = latestCrop
                                    val l = offsetX + c.left * displayW
                                    val t = offsetY + c.top * displayH
                                    val r = offsetX + c.right * displayW
                                    val b = offsetY + c.bottom * displayH

                                    val dTL = hypot(pos.x - l, pos.y - t)
                                    val dTR = hypot(pos.x - r, pos.y - t)
                                    val dBL = hypot(pos.x - l, pos.y - b)
                                    val dBR = hypot(pos.x - r, pos.y - b)

                                    val minCorner = min(min(dTL, dTR), min(dBL, dBR))
                                    activeTarget = when {
                                        minCorner <= handleHitRadius && minCorner == dTL -> DragTarget.TOP_LEFT
                                        minCorner <= handleHitRadius && minCorner == dTR -> DragTarget.TOP_RIGHT
                                        minCorner <= handleHitRadius && minCorner == dBL -> DragTarget.BOTTOM_LEFT
                                        minCorner <= handleHitRadius && minCorner == dBR -> DragTarget.BOTTOM_RIGHT
                                        pos.x in l..r && pos.y in t..b -> DragTarget.MOVE
                                        else -> null
                                    }
                                },
                                onDragEnd = { activeTarget = null },
                                onDragCancel = { activeTarget = null },
                                onDrag = { change, dragAmount ->
                                    val target = activeTarget ?: return@detectDragGestures
                                    change.consume()
                                    val dx = dragAmount.x / displayW
                                    val dy = dragAmount.y / displayH
                                    val minSize = 0.14f
                                    val c = latestCrop
                                    val updated = when (target) {
                                        DragTarget.TOP_LEFT -> c.copy(
                                            left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                            top = (c.top + dy).coerceIn(0f, c.bottom - minSize)
                                        )
                                        DragTarget.TOP_RIGHT -> c.copy(
                                            right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                            top = (c.top + dy).coerceIn(0f, c.bottom - minSize)
                                        )
                                        DragTarget.BOTTOM_LEFT -> c.copy(
                                            left = (c.left + dx).coerceIn(0f, c.right - minSize),
                                            bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f)
                                        )
                                        DragTarget.BOTTOM_RIGHT -> c.copy(
                                            right = (c.right + dx).coerceIn(c.left + minSize, 1f),
                                            bottom = (c.bottom + dy).coerceIn(c.top + minSize, 1f)
                                        )
                                        DragTarget.MOVE -> {
                                            val w = c.right - c.left
                                            val h = c.bottom - c.top
                                            val newL = (c.left + dx).coerceIn(0f, 1f - w)
                                            val newT = (c.top + dy).coerceIn(0f, 1f - h)
                                            NormalizedCropRect(
                                                left = newL,
                                                top = newT,
                                                right = newL + w,
                                                bottom = newT + h
                                            )
                                        }
                                    }
                                    onCropChange(updated)
                                }
                            )
                        }
                ) {
                    val l = offsetX + cropRect.left * displayW
                    val t = offsetY + cropRect.top * displayH
                    val r = offsetX + cropRect.right * displayW
                    val b = offsetY + cropRect.bottom * displayH
                    val boxW = (r - l).coerceAtLeast(1f)
                    val boxH = (b - t).coerceAtLeast(1f)

                    val scrim = Color(0x99070B14)
                    drawRect(scrim, Offset.Zero, Size(size.width, t))
                    drawRect(scrim, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(scrim, Offset(0f, t), Size(l, boxH))
                    drawRect(scrim, Offset(r, t), Size(size.width - r, boxH))

                    // Rule-of-thirds grid lines
                    val gridColor = Color.White.copy(alpha = 0.22f)
                    drawLine(gridColor, Offset(l + boxW / 3f, t), Offset(l + boxW / 3f, b), 1.dp.toPx())
                    drawLine(gridColor, Offset(l + 2f * boxW / 3f, t), Offset(l + 2f * boxW / 3f, b), 1.dp.toPx())
                    drawLine(gridColor, Offset(l, t + boxH / 3f), Offset(r, t + boxH / 3f), 1.dp.toPx())
                    drawLine(gridColor, Offset(l, t + 2f * boxH / 3f), Offset(r, t + 2f * boxH / 3f), 1.dp.toPx())

                    // Outer border
                    drawRect(
                        color = AuraCyan.copy(alpha = 0.7f),
                        topLeft = Offset(l, t),
                        size = Size(boxW, boxH),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
                    )

                    // Corner handles
                    val bracketLen = 22.dp.toPx().coerceAtMost(min(boxW, boxH) / 2.5f)
                    val stroke = 4.dp.toPx()
                    drawLine(AuraCyan, Offset(l, t), Offset(l + bracketLen, t), stroke, StrokeCap.Round)
                    drawLine(AuraCyan, Offset(l, t), Offset(l, t + bracketLen), stroke, StrokeCap.Round)

                    drawLine(AuraCyan, Offset(r - bracketLen, t), Offset(r, t), stroke, StrokeCap.Round)
                    drawLine(AuraCyan, Offset(r, t), Offset(r, t + bracketLen), stroke, StrokeCap.Round)

                    drawLine(AuraCyan, Offset(l, b - bracketLen), Offset(l, b), stroke, StrokeCap.Round)
                    drawLine(AuraCyan, Offset(l, b), Offset(l + bracketLen, b), stroke, StrokeCap.Round)

                    drawLine(AuraCyan, Offset(r - bracketLen, b), Offset(r, b), stroke, StrokeCap.Round)
                    drawLine(AuraCyan, Offset(r, b - bracketLen), Offset(r, b), stroke, StrokeCap.Round)
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRotateClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("rotate_image_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianSurfaceElevated,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RotateRight,
                                contentDescription = null,
                                tint = AuraCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_rotate),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = onResetCropClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("reset_crop_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianSurfaceElevated,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CropFree,
                                contentDescription = null,
                                tint = AuraViolet,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_reset_crop),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Button(
                        onClick = onSolveClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("solve_math_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuraCyan,
                            contentColor = Color(0xFF02161E)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.action_solve_math),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
