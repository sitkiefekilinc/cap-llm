package com.google.mediapipe.examples.llminference.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.google.mediapipe.examples.llminference.logic.Model

object PromptResultStore {
    val results = mutableStateMapOf<String, List<PromptResult>>()

    /** Called once on app start — populates results from disk so "View Dialogues"
     *  and cached analysis are available without re-running prompts. */
    fun initFromDisk(context: Context) {
        Model.entries.forEach { model ->
            if (!results.containsKey(model.name)) {
                val cached = AnalysisHistoryStore.load(context, model.name)
                if (!cached.isNullOrEmpty()) {
                    results[model.name] = cached
                }
            }
        }
    }
}
