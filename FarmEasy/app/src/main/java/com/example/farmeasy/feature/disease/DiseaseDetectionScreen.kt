package com.example.farmeasy.feature.disease

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.domain.model.CropDiseaseAnalysis
import com.example.farmeasy.domain.model.CropImageKind
import com.example.farmeasy.ui.components.*
import com.example.farmeasy.ui.theme.Spacing
import com.example.farmeasy.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiseaseDetectionScreen(
    uiState: DiseaseUiState,
    onEvent: (DiseaseUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { onEvent(DiseaseUiEvent.ImageSelected(it.toString())) }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var pending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        pending?.let {
            if (saved) onEvent(DiseaseUiEvent.ImageSelected(it))
            else context.contentResolver.delete(android.net.Uri.parse(it), null, null)
        }
        pending = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crop Identification", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (uiState.history.isNotEmpty()) {
                        IconButton(onClick = { onEvent(DiseaseUiEvent.ClearHistory) }) {
                            Icon(imageVector = Icons.Default.DeleteSweep, contentDescription = "Clear History")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.medium)
        ) {
            Text(
                text = "Choose a clear photo of one leaf, fruit, or vegetable.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(enabled = !uiState.isAnalyzing, onClick = {
                try {
                    val directory = java.io.File(context.cacheDir, "crop-photos").apply { mkdirs() }
                    val file = java.io.File.createTempFile("crop-", ".jpg", directory)
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.crop.photos", file)
                    pending = uri.toString()
                    camera.launch(uri)
                } catch (e: Exception) {
                    pending?.let { context.contentResolver.delete(android.net.Uri.parse(it), null, null) }
                    pending = null
                    onEvent(DiseaseUiEvent.CameraUnavailable)
                }
            }) { Text("Take photo") }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(Spacing.cornerRadiusMedium))
                    .background(
                        if (uiState.imageUriString != null)
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                        else
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                    .border(
                        1.5.dp,
                        if (uiState.imageUriString != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        RoundedCornerShape(Spacing.cornerRadiusMedium)
                    )
                    .clickable(enabled = !uiState.isAnalyzing) { galleryLauncher.launch("image/*") },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.imageUriString != null) Icons.Default.CheckCircle else Icons.Default.AddAPhoto,
                        contentDescription = "Select crop photo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (uiState.imageUriString != null) "Photo selected (tap to change)" else "Choose from gallery",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.imageUriString != null) "Ready to identify" else "JPG or PNG",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            PrimaryButton(
                text = "Identify image",
                onClick = { onEvent(DiseaseUiEvent.AnalyzeClicked) },
                enabled = uiState.imageUriString != null,
                isLoading = uiState.isAnalyzing,
                icon = Icons.Default.Search
            )

            if (uiState.errorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(Spacing.cornerRadiusMedium),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = uiState.errorMessage,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Current Diagnosis Result Section
            if (uiState.currentAnalysis != null) {
                Spacer(modifier = Modifier.height(24.dp))
                DiagnosisResultSection(
                    analysis = uiState.currentAnalysis,
                    onDismiss = { onEvent(DiseaseUiEvent.ClearCurrentResult) }
                )
            }

            // Historical Analyses Section
            if (uiState.history.isNotEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "Previous Disease Assessments",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))
                uiState.history.forEach { item ->
                    DiseaseResultCard(analysis = item)
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DiagnosisResultSection(
    analysis: CropDiseaseAnalysis,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Spacing.cornerRadiusMedium),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (analysis.imageKind == CropImageKind.PRODUCE) "Produce identification" else "Leaf assessment",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = analysis.topPrediction.conditionName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            if (analysis.topPrediction.scientificName.isNotBlank()) {
                Text(
                    text = "Pathogen: ${analysis.topPrediction.scientificName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Confidence Score
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Model confidence", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "${(analysis.topPrediction.confidence * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { analysis.topPrediction.confidence },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
            )
            if (analysis.imageKind == CropImageKind.PRODUCE) return@Column

            // Top-5 Predictions List if available
            if (analysis.alternativePredictions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Top Model Predictions:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                val allPredictions = listOf(analysis.topPrediction) + analysis.alternativePredictions
                allPredictions.take(5).forEachIndexed { idx, pred ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}. ${pred.conditionName}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(pred.confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (analysis.topPrediction.rootCause.isNotBlank()) {
                Text(text = "Likely cause", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(text = analysis.topPrediction.rootCause, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(12.dp))
            }
            Text(text = if (analysis.topPrediction.rootCause.isBlank()) "Condition details" else "Visible signs to check", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(text = analysis.topPrediction.symptoms, style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(12.dp))

            if (analysis.topPrediction.conditionName.endsWith(" - healthy", ignoreCase = true)) {
                Text(text = analysis.topPrediction.preventiveMeasures, style = MaterialTheme.typography.bodyMedium)
                return@Column
            }

            // Biological management
            Text(text = "Biological & Organic Treatment:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(text = analysis.topPrediction.biologicalTreatment, style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(12.dp))

            // Chemical treatment
            Text(text = "Chemical management", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(text = analysis.topPrediction.chemicalTreatment, style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(12.dp))

            // Preventive measures
            Text(text = "Preventive & Cultural Practices:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(text = analysis.topPrediction.preventiveMeasures, style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(16.dp))

            // Safety Warning
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Always adhere to CIB&RC approved labels, protective gear, and pre-harvest intervals before chemical application.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
