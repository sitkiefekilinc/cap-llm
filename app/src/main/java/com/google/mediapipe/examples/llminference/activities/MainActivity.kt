package com.google.mediapipe.examples.llminference.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.ui.screens.*
import com.google.mediapipe.examples.llminference.ui.theme.LLMInferenceTheme
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisViewModel
import com.google.mediapipe.examples.llminference.viewmodel.ComparisonViewModel

const val START_SCREEN           = "start_screen"
const val LOAD_SCREEN            = "load_screen"
const val CHAT_SCREEN            = "chat_screen"
const val ANALYSIS_SCREEN        = "analysis_screen"
const val ANALYSIS_RESULT_SCREEN = "analysis_result_screen"
const val COMPARISON_SCREEN      = "comparison_screen"
const val API_KEY_SCREEN         = "api_key_screen"
const val DIALOGUES_SCREEN       = "dialogues_screen"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LLMInferenceTheme {
                var nextDestinationAfterLoading by remember { mutableStateOf(CHAT_SCREEN) }

                Scaffold(topBar = { AppBar() }) { innerPadding ->
                    Surface(
                        modifier = Modifier.fillMaxSize().padding(innerPadding),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        val navController = rememberNavController()
                        val startDestination = intent.getStringExtra("NAVIGATE_TO") ?: START_SCREEN

                        NavHost(navController = navController, startDestination = startDestination) {

                            composable(START_SCREEN) {
                                SelectionRoute(
                                    onNavigateToChat = {
                                        nextDestinationAfterLoading = CHAT_SCREEN
                                        navController.navigate(LOAD_SCREEN)
                                    },
                                    onNavigateToAnalysis = {
                                        nextDestinationAfterLoading = ANALYSIS_SCREEN
                                        navController.navigate(LOAD_SCREEN)
                                    },
                                    onNavigateToComparison = {
                                        navController.navigate(COMPARISON_SCREEN)
                                    },
                                    onNavigateToApiKey = {
                                        navController.navigate(API_KEY_SCREEN)
                                    },
                                    onNavigateToDialogues = { modelName ->
                                        navController.navigate("$DIALOGUES_SCREEN/$modelName")
                                    }
                                )
                            }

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

                            composable(CHAT_SCREEN) {
                                ChatRoute(onClose = {
                                    navController.navigate(START_SCREEN) {
                                        popUpTo(CHAT_SCREEN) { inclusive = true }
                                    }
                                })
                            }

                            composable(ANALYSIS_SCREEN) {
                                val context = LocalContext.current
                                val analysisViewModel: AnalysisViewModel = viewModel(
                                    factory = AnalysisViewModel.getFactory(context)
                                )
                                AnalysisScreen(
                                    viewModel = analysisViewModel,
                                    onBack = {
                                        navController.navigate(START_SCREEN) {
                                            popUpTo(ANALYSIS_SCREEN) { inclusive = true }
                                        }
                                    },
                                    onResultReady = {
                                        navController.navigate(ANALYSIS_RESULT_SCREEN) {
                                            popUpTo(ANALYSIS_SCREEN) { inclusive = true }
                                        }
                                    }
                                )
                            }

                            composable(ANALYSIS_RESULT_SCREEN) {
                                AnalysisResultScreen(
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(COMPARISON_SCREEN) {
                                val context = LocalContext.current
                                val comparisonViewModel: ComparisonViewModel = viewModel(
                                    factory = ComparisonViewModel.getFactory(context)
                                )
                                ComparisonScreen(
                                    viewModel = comparisonViewModel,
                                    onBack = { navController.popBackStack() },
                                    onResultReady = {
                                        navController.navigate(ANALYSIS_RESULT_SCREEN) {
                                            popUpTo(COMPARISON_SCREEN) { inclusive = true }
                                        }
                                    }
                                )
                            }

                            composable(API_KEY_SCREEN) {
                                ApiKeyScreen(onBack = { navController.popBackStack() })
                            }

                            composable("$DIALOGUES_SCREEN/{modelName}") { backStackEntry ->
                                val modelName = backStackEntry.arguments?.getString("modelName") ?: ""
                                DialoguesScreen(
                                    modelName = modelName,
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
                title = { Text(stringResource(R.string.app_name)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                ),
            )
            Box(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
                Text(
                    text = stringResource(R.string.disclaimer),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            }
        }
    }
}