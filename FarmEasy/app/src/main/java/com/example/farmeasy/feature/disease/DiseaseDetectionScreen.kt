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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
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
    fun t(en: String, hi: String, mr: String) = when (uiState.language) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
    var deleting by remember { mutableStateOf<String?>(null) }
    deleting?.let { id ->
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text(t("Delete this report and photo?", "यह रिपोर्ट और तस्वीर हटाएँ?", "हा अहवाल आणि फोटो हटवायचा?")) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                onEvent(DiseaseUiEvent.Delete(id))
            }) { Text(t("Delete", "हटाएँ", "हटवा")) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("Cancel", "रद्द करें", "रद्द करा")) } })
    }
    val scroll = rememberScrollState()
    LaunchedEffect(uiState.currentAnalysis?.id) { if (uiState.currentAnalysis != null) scroll.scrollTo(0) }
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
                title = { Text(t("Crop health", "फसल का स्वास्थ्य", "पीक आरोग्य"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(Spacing.medium)
        ) {
            Text(
                text = t("Photograph one plant part in daylight. Include the edges of any spots.", "दिन के उजाले में एक पत्ती या फल की तस्वीर लें। धब्बों के किनारे दिखाएँ।", "दिवसा एका पानाचा किंवा फळाचा स्पष्ट फोटो घ्या. डागांच्या कडा दिसू द्या."),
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
            }) { Text(t("Take photo", "फोटो लें", "फोटो घ्या")) }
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
                val preview by produceState<android.graphics.Bitmap?>(null, uiState.photo, uiState.imageUriString) {
                    value = null
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            uiState.imageUriString?.let {
                                com.example.farmeasy.core.ml.decodeCropImage(context, android.net.Uri.parse(it), 768)
                            } ?: uiState.photo?.let {
                                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
                                if (maxOf(bounds.outWidth, bounds.outHeight) <= 768)
                                    android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) else null
                            }
                        } catch (_: java.io.IOException) { null }
                        catch (_: SecurityException) { null }
                        catch (_: IllegalArgumentException) { null }
                    }
                }
                val bitmap = preview
                if (bitmap != null) Image(bitmap.asImageBitmap(), t("Crop photo", "फसल की तस्वीर", "पिकाचा फोटो"), Modifier.fillMaxSize())
                else Column(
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
                        text = if (uiState.imageUriString != null) t("Change photo", "फोटो बदलें", "फोटो बदला") else t("Choose from gallery", "गैलरी से चुनें", "गॅलरीतून निवडा"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.imageUriString != null) t("Ready", "तैयार", "तयार") else "JPG or PNG",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            if (uiState.imageUriString != null || uiState.photo != null) {
                TextButton(enabled = !uiState.isAnalyzing, onClick = { galleryLauncher.launch("image/*") }) {
                    Text(t("Change photo", "फोटो बदलें", "फोटो बदला"))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Text(t("Groq will check the photo with available district and weather information. FarmEasy saves the photo and report privately to your account.",
                "Groq फोटो और उपलब्ध जिले व मौसम की जानकारी जाँचेगा। फोटो और रिपोर्ट आपके निजी खाते में सहेजे जाएँगे।",
                "Groq फोटो आणि उपलब्ध जिल्हा व हवामानाची माहिती तपासेल. फोटो आणि अहवाल तुमच्या खाजगी खात्यात जतन होतील."),
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = t("Check health & save", "जाँचें और सहेजें", "तपासा आणि जतन करा"),
                onClick = { onEvent(DiseaseUiEvent.AnalyzeClicked) },
                enabled = uiState.imageUriString != null && uiState.retrySeconds == 0 && !uiState.isAnalyzing,
                isLoading = uiState.isAnalyzing,
                icon = Icons.Default.Search
            )

            if (uiState.retrySeconds > 0) {
                val delay = "%d:%02d".format(uiState.retrySeconds / 60, uiState.retrySeconds % 60)
                val message = if (uiState.accountLimit) {
                    t("You’ve used this hour’s 20 scans and chat requests. Try again in $delay.",
                        "इस घंटे की 20 जाँच और चैट की सीमा पूरी हुई। $delay बाद फिर प्रयास करें।",
                        "या तासातील 20 तपासण्या आणि चॅटची मर्यादा संपली. $delay नंतर पुन्हा प्रयत्न करा.")
                } else {
                    t("The AI service is busy. Keep this photo and try again in $delay.",
                        "AI सेवा व्यस्त है। इसी फोटो से $delay बाद फिर प्रयास करें।",
                        "AI सेवा व्यस्त आहे. याच फोटोसह $delay नंतर पुन्हा प्रयत्न करा.")
                }
                Text(message, modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
            }
            if (uiState.isAnalyzing) Text(t("Checking the photo and preparing advice…", "फोटो की जाँच और सलाह तैयार हो रही है…", "फोटो तपासून सल्ला तयार करत आहोत…"))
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
                            text = when {
                                uiState.analysisState is AnalysisState.LowConfidence -> t("Uncertain. Try a sharp close-up of a single affected part. If symptoms persist, ask a local agronomist.", "पहचान स्पष्ट नहीं है। एक प्रभावित हिस्से की साफ तस्वीर लें। लक्षण बने रहें तो कृषि विशेषज्ञ से पूछें।", "निदान अनिश्चित आहे. एका बाधित भागाचा स्पष्ट फोटो घ्या. लक्षणे कायम असल्यास कृषी तज्ज्ञांचा सल्ला घ्या.")
                                uiState.errorMessage == "profile" -> t("Complete your farmer profile to scan.", "जाँच के लिए अपनी प्रोफ़ाइल पूरी करें।", "तपासणीसाठी प्रोफाइल पूर्ण करा.")
                                uiState.errorMessage == "auth" -> t("Sign in to check crop health.", "जाँच के लिए लॉग इन करें।", "तपासणीसाठी लॉग इन करा.")
                                uiState.errorMessage == "photo" -> t("Could not load saved photo.", "फोटो नहीं खुला।", "फोटो उघडता आला नाही.")
                                uiState.errorMessage == "delete" -> t("Could not delete. Retry.", "हटा नहीं सके। फिर कोशिश करें।", "हटवता आले नाही. पुन्हा प्रयत्न करा.")
                                else -> t("Could not complete the check. Check your connection and photo, then retry.", "फोटो और इंटरनेट जाँचें फिर कोशिश करें।", "फोटो आणि इंटरनेट तपासून पुन्हा प्रयत्न करा.")
                            },
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Current Diagnosis Result Section
            if (uiState.currentAnalysis != null) {
                Spacer(modifier = Modifier.height(24.dp))
                val report = uiState.currentAnalysis
                val p = report.topPrediction
                val part = when (report.part) {
                    "leaf" -> t("Leaf", "पत्ती", "पान")
                    "fruit" -> t("Fruit", "फल", "फळ")
                    "stem" -> t("Stem", "तना", "खोड")
                    "root" -> t("Root", "जड़", "मूळ")
                    "tuber" -> t("Tuber", "कंद", "कंद")
                    "pod" -> t("Pod", "फली", "शेंग")
                    "bulb" -> t("Bulb", "बल्ब", "कंद")
                    "flower" -> t("Flower", "फूल", "फूल")
                    else -> t("Plant", "पौधा", "रोप")
                }
                val status = when (report.status) {
                    "healthy" -> t("No visible damage", "नुकसान नहीं दिखा", "नुकसान दिसले नाही")
                    "pest" -> t("Possible pest damage", "संभावित कीट", "किडीची शक्यता")
                    "nutrient" -> t("Possible nutrient stress", "संभावित पोषण कमी", "पोषण कमतरतेची शक्यता")
                    "disease" -> t("Possible disease", "संभावित रोग", "रोगाची शक्यता")
                    else -> t("Older local result", "पुराना परिणाम", "जुना निकाल")
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${report.cropName} · $part", color = MaterialTheme.colorScheme.primary)
                        Text(status, style = MaterialTheme.typography.labelLarge)
                        Text(p.conditionName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (!report.saved && report.status != "local") Text(t("Report ready, but saving failed.", "रिपोर्ट सहेजी नहीं गई।", "अहवाल जतन झाला नाही."), color = StatusWarning)
                        p.confidence?.let {
                            Text(t("Leaf model score", "पत्ती मॉडल स्कोर", "पान मॉडेल गुण") + " · ${(it * 100).toInt()}%")
                        } ?: Text(t("Vision only · No measured confidence", "केवल दृश्य जाँच · स्कोर उपलब्ध नहीं", "फक्त दृश्य तपासणी · गुण उपलब्ध नाहीत"))
                        Text(t("Severity unknown. Confirm before treatment.", "गंभीरता अज्ञात। इलाज से पहले पुष्टि करें।", "तीव्रता अज्ञात. उपचारापूर्वी खात्री करा."), style = MaterialTheme.typography.bodySmall)
                        val chemical = if (report.status in setOf("healthy", "nutrient")) {
                            t("No pesticide indicated by this check.", "इस जाँच से कीटनाशक की जरूरत नहीं दिखती।", "या तपासणीनुसार कीटकनाशकाची गरज दिसत नाही.")
                        } else t("No verified product or dose available. Ask your local KVK to confirm the cause and check the registered crop and target on the label before use.",
                            "सत्यापित दवा या खुराक उपलब्ध नहीं। कृषि विज्ञान केंद्र से पुष्टि करें और लेबल पर फसल और रोग की मंजूरी जाँचें।",
                            "प्रमाणित औषध किंवा मात्रा उपलब्ध नाही. कृषी विज्ञान केंद्रात खात्री करा आणि लेबलवरील पीक व रोगाची नोंद तपासा.")
                        listOf(
                            t("First steps", "पहले कदम", "पहिली पावले") to p.action,
                            t("Visible signs", "दिखने वाले लक्षण", "दिसणारी लक्षणे") to p.symptoms,
                            t("Possible cause", "संभावित कारण", "संभाव्य कारण") to p.rootCause,
                            t("What to check and risks", "जाँच और नुकसान", "तपासणी आणि धोका") to p.damage,
                            t("Nonchemical care", "जैविक देखभाल", "सेंद्रिय काळजी") to p.biologicalTreatment,
                            t("Chemical safety", "रसायन सुरक्षा", "रासायनिक सुरक्षा") to chemical,
                            t("Prevention", "बचाव", "प्रतिबंध") to p.preventiveMeasures,
                            t("Seasonal advice", "मौसमी सलाह", "हंगामी सल्ला") to p.regional
                        ).forEach { (heading, detail) ->
                            if (detail.isNotBlank()) {
                                HorizontalDivider()
                                Text(heading, fontWeight = FontWeight.Bold)
                                Text(detail)
                            }
                        }
                        TextButton(onClick = { onEvent(DiseaseUiEvent.ClearCurrentResult) }) {
                            Text(t("Close", "बंद करें", "बंद करा"))
                        }
                    }
                }
            }

            if (uiState.historyError) Text(t("Saved history unavailable", "पिछली रिपोर्ट उपलब्ध नहीं", "जुने अहवाल उपलब्ध नाहीत"))
            if (uiState.history.isNotEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = t("Recent reports", "पिछली रिपोर्ट", "मागील अहवाल"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))
                uiState.history.forEach { item ->
                    DiseaseResultCard(analysis = item) { onEvent(DiseaseUiEvent.Open(item)) }
                    if (item.saved) TextButton(onClick = { deleting = item.id }, enabled = !uiState.isAnalyzing) {
                        Text(t("Delete report", "रिपोर्ट हटाएँ", "अहवाल हटवा"))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}
