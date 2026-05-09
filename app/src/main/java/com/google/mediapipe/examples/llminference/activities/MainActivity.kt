package com.google.mediapipe.examples.llminference.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.mediapipe.examples.llminference.ui.theme.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.ui.screens.*
import com.google.mediapipe.examples.llminference.ui.theme.LLMInferenceTheme
import com.google.mediapipe.examples.llminference.viewmodel.BatchViewModel
import com.google.mediapipe.examples.llminference.viewmodel.EvaluationQueue
import com.google.mediapipe.examples.llminference.viewmodel.EvaluationViewModel
import com.google.mediapipe.examples.llminference.viewmodel.SequenceViewModel
import com.google.mediapipe.examples.llminference.logic.InferenceModel

// Ekran Sabitleri
const val START_SCREEN = "start_screen"
const val LOAD_SCREEN = "load_screen"
const val CHAT_SCREEN = "chat_screen"
const val BATCH_TEST_SCREEN = "batch_test_screen"
const val SEQUENCE_TEST_SCREEN = "sequence_test_screen"
const val EVALUATION_SCREEN = "evaluation_screen"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LLMInferenceTheme {
                // Yükleme bittiğinde nereye gideceğimizi tutan değişken
                var nextDestinationAfterLoading by remember { mutableStateOf(CHAT_SCREEN) }

                Scaffold(
                    topBar = { AppBar() }
                ) { innerPadding ->
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        val navController = rememberNavController()
                        val startDestination = intent.getStringExtra("NAVIGATE_TO") ?: START_SCREEN

                        NavHost(
                            navController = navController,
                            startDestination = startDestination
                        ) {

                            composable(START_SCREEN) {
                                SelectionRoute(
                                    onNavigateToChat = {
                                        nextDestinationAfterLoading = CHAT_SCREEN
                                        navController.navigate(LOAD_SCREEN)
                                    },
                                    onNavigateToBatch = {
                                        nextDestinationAfterLoading = BATCH_TEST_SCREEN
                                        navController.navigate(LOAD_SCREEN)
                                    },
                                    onNavigateToSequence = {
                                        nextDestinationAfterLoading = SEQUENCE_TEST_SCREEN
                                        navController.navigate(LOAD_SCREEN)
                                    }
                                )
                            }

                            // 2. YÜKLEME VE İNDİRME EKRANI (CRASH ÖNLEYİCİ)
                            composable(LOAD_SCREEN) {
                                LoadingRoute(
                                    onModelLoaded = {
                                        navController.navigate(nextDestinationAfterLoading) {
                                            popUpTo(LOAD_SCREEN) { inclusive = true }
                                        }
                                    },
                                    onGoBack = { navController.popBackStack() }
                                )
                            }

                            // 3. SOHBET EKRANI
                            composable(CHAT_SCREEN) {
                                ChatRoute(onClose = {
                                    navController.navigate(START_SCREEN) {
                                        popUpTo(CHAT_SCREEN) { inclusive = true }
                                    }
                                })
                            }

                            // 4. KARŞILAŞTIRMALI ANALİZ (BATCH) EKRANI
                            composable(BATCH_TEST_SCREEN) {
                                val context = LocalContext.current
                                val batchViewModel: BatchViewModel = viewModel(
                                    factory = BatchViewModel.getFactory(context)
                                )
                                BatchTestScreen(
                                    viewModel = batchViewModel,
                                    onBack = {
                                        navController.navigate(START_SCREEN) {
                                            popUpTo(BATCH_TEST_SCREEN) { inclusive = true }
                                        }
                                    },
                                    onEvaluate = { items ->
                                        EvaluationQueue.items = items
                                        EvaluationQueue.sourceModelName = InferenceModel.model.name
                                        navController.navigate(EVALUATION_SCREEN)
                                    }
                                )
                            }

                            // 5. SEQUENCE ANALİZ EKRANI
                            composable(SEQUENCE_TEST_SCREEN) {
                                val context = LocalContext.current
                                val sequenceViewModel: SequenceViewModel = viewModel(
                                    factory = SequenceViewModel.getFactory(context)
                                )
                                SequenceTestScreen(
                                    viewModel = sequenceViewModel,
                                    onBack = {
                                        navController.navigate(START_SCREEN) {
                                            popUpTo(SEQUENCE_TEST_SCREEN) { inclusive = true }
                                        }
                                    },
                                    onEvaluate = { items ->
                                        EvaluationQueue.items = items
                                        EvaluationQueue.sourceModelName = InferenceModel.model.name
                                        navController.navigate(EVALUATION_SCREEN)
                                    }
                                )
                            }

                            // 6. KALİTE DEĞERLENDİRME EKRANI
                            composable(EVALUATION_SCREEN) {
                                val context = LocalContext.current
                                val evalViewModel: EvaluationViewModel = viewModel(
                                    factory = EvaluationViewModel.getFactory(context)
                                )
                                EvaluationScreen(
                                    viewModel = evalViewModel,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun AppBar() {
        Column(modifier = Modifier.fillMaxWidth()) {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.app_name),
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkSurface,
                    titleContentColor = TextPrimary,
                ),
            )
            // Gradient accent line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(listOf(TealDark, TealPrimary, TealLight))
                    )
            )
            // Disclaimer
            Box(modifier = Modifier
                .fillMaxWidth()
                .background(DarkCard)
            ) {
                Text(
                    text = stringResource(R.string.disclaimer),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            }
        }
    }
}