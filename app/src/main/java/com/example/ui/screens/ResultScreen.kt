package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MathSolution
import com.example.data.model.SolutionStep
import com.example.ui.theme.AuraAmber
import com.example.ui.theme.AuraAmberContainer
import com.example.ui.theme.AuraCyan
import com.example.ui.theme.AuraCyanContainer
import com.example.ui.theme.AuraEmerald
import com.example.ui.theme.AuraEmeraldContainer
import com.example.ui.theme.AuraViolet
import com.example.ui.theme.MathExpressionLargeStyle
import com.example.ui.theme.MathExpressionMediumStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun ResultScreen(
    solution: MathSolution,
    previewBitmap: Bitmap?,
    onCopySolutionClick: () -> Unit,
    onScanAnotherClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onScanAnotherClick)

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
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (solution.isSamplePreview) {
                    item {
                        FirebaseNoticeBanner()
                    }
                }

                item {
                    ExtractedQuestionCard(
                        solution = solution,
                        previewBitmap = previewBitmap
                    )
                }

                item {
                    Text(
                        text = stringResource(R.string.result_steps_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                }

                itemsIndexed(
                    items = solution.steps,
                    key = { index, step -> "${index}_${step.stepNumber}" }
                ) { _, step ->
                    SolutionStepCard(step = step)
                }

                item {
                    FinalAnswerCard(finalAnswer = solution.finalAnswer)
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            ResultActionFooter(
                onCopySolutionClick = onCopySolutionClick,
                onScanAnotherClick = onScanAnotherClick
            )
        }
    }
}

@Composable
private fun FirebaseNoticeBanner() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("firebase_notice_banner"),
        shape = RoundedCornerShape(14.dp),
        color = AuraAmberContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, AuraAmber.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = AuraAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.firebase_notice_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ExtractedQuestionCard(
    solution: MathSolution,
    previewBitmap: Bitmap?
) {
    val thumb = remember(previewBitmap) { previewBitmap?.asImageBitmap() }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("extracted_question_card"),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, AuraCyan.copy(alpha = 0.4f)),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceElevated)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.result_question_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = AuraCyan
                )
                Surface(
                    shape = CircleShape,
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder)
                ) {
                    Text(
                        text = solution.topic,
                        style = MaterialTheme.typography.labelSmall,
                        color = AuraViolet,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = stringResource(R.string.cd_cropped_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBg)
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, ObsidianBorder)
            ) {
                Text(
                    text = solution.extractedQuestion,
                    style = MathExpressionLargeStyle,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun SolutionStepCard(step: SolutionStep) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("solution_step_card_${step.stepNumber}"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = AuraCyanContainer
                ) {
                    Text(
                        text = "Step ${step.stepNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AuraCyan,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = step.explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            if (step.expression.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianSurfaceElevated
                ) {
                    Text(
                        text = step.expression,
                        style = MathExpressionMediumStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FinalAnswerCard(finalAnswer: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("final_answer_card"),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, AuraEmerald.copy(alpha = 0.7f)),
        colors = CardDefaults.cardColors(containerColor = AuraEmeraldContainer.copy(alpha = 0.55f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            AuraEmeraldContainer.copy(alpha = 0.85f),
                            AuraCyanContainer.copy(alpha = 0.5f)
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = AuraEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.result_final_answer_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = AuraEmerald
                    )
                }
                Text(
                    text = finalAnswer,
                    style = MathExpressionLargeStyle,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun ResultActionFooter(
    onCopySolutionClick: () -> Unit,
    onScanAnotherClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCopySolutionClick,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("copy_solution_button"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AuraCyan.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ObsidianSurfaceElevated,
                    contentColor = AuraCyan
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_copy_solution),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Button(
                onClick = onScanAnotherClick,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("scan_another_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AuraCyan,
                    contentColor = Color(0xFF02161E)
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_scan_another),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
