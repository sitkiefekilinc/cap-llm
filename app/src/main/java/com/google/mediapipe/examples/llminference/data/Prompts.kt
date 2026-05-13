package com.google.mediapipe.examples.llminference.data

// TODO: Replace with the full 100-prompt JSON file when ready.
// Expected JSON format per item:
// {
//   "id": 1, "dataset": "mmlu_stem", "subcategory": "abstract_algebra",
//   "type": "standalone",           // "standalone" | "chain"
//   "chain_id": null,               // null for standalone, e.g. "tr_tarih_01" for chain
//   "chain_pos": null,              // null for standalone, 1-based int for chain
//   "prompt": "...",
//   "expected": "B"                 // optional — correct answer for MC/math
// }
object Prompts {
    val items: List<PromptItem> = listOf(
        // Standalone examples
        PromptItem(1, "mmlu_stem", "abstract_algebra", "standalone", null, null,
            "Which of the following sets forms a group under multiplication? A) {0,1,2,3}  B) {1,−1,i,−i}  C) {1,2,3,4}  D) {0,1}",
            "B"),
        PromptItem(2, "gsm8k", "arithmetic", "standalone", null, null,
            "A store sells apples for \$1.20 each. If you buy 15 apples, how much change do you get from \$20?",
            "2"),
        PromptItem(3, "tr_benchmark", "kultur_deyim", "standalone", null, null,
            "'Pişmiş kelle gibi sırıtmak' deyiminin anlamını açıkla ve bu deyimin geçtiği doğal bir diyalog kurgula.",
            null),

        // Conversation chain example (3 steps)
        PromptItem(4, "tr_benchmark", "tarih", "chain", "tr_tarih_01", 1,
            "Osmanlı'nın 19. yüzyılda Batılı güçlerle ilişkisini ve Tanzimat/Islahat reformlarını kısaca özetle.",
            null),
        PromptItem(5, "tr_benchmark", "tarih", "chain", "tr_tarih_01", 2,
            "Az önce bahsettiğin reform sürecinin sonuçlarını göz önünde bulundurarak Osmanlı'nın I. Dünya Savaşı'na giriş kararıyla bu süreç arasındaki bağlantıyı açıkla.",
            null),
        PromptItem(6, "tr_benchmark", "tarih", "chain", "tr_tarih_01", 3,
            "Bahsettiklerini değerlendirerek, Osmanlı'dan Cumhuriyet'e geçişte en belirleyici kırılma noktasının hangisi olduğunu düşünüyorsun ve neden?",
            null)
    )
}