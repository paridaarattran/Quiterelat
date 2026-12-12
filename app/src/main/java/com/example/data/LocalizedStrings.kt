package com.example.data

data class LocalizedUiCopy(
    val navShield: String,
    val navVoice: String,
    val navActivity: String,
    val navLiveAi: String,
    val navRules: String,
    val shieldArmed: String,
    val shieldStandby: String,
    val activateShield: String,
    val disarmShield: String,
    val talkToAi: String,
    val stopListening: String,
    val voiceStudioTitle: String,
    val voiceStudioSubtitle: String,
    val speakGreeting: String,
    val playBriefing: String
)

object LocalizedStrings {
    fun forLanguage(language: AssistantLanguage): LocalizedUiCopy = when (language) {
        AssistantLanguage.HINDI -> LocalizedUiCopy(
            navShield = "शील्ड",
            navVoice = "वॉइस AI",
            navActivity = "लॉग",
            navLiveAi = "लाइव AI",
            navRules = "नियम",
            shieldArmed = "सक्रिय",
            shieldStandby = "बंद",
            activateShield = "बिज़ी शील्ड चालू करें",
            disarmShield = "शील्ड बंद करें",
            talkToAi = "AI से बोलें",
            stopListening = "सुनना बंद करें",
            voiceStudioTitle = "AI वॉइस असिस्टेंट",
            voiceStudioSubtitle = "बोलकर कॉल, संदेश और भाषा नियंत्रित करें",
            speakGreeting = "कॉल ग्रीटिंग सुनें",
            playBriefing = "वॉइस ब्रीफिंग"
        )

        AssistantLanguage.ODIA -> LocalizedUiCopy(
            navShield = "ସିଲ୍ଡ",
            navVoice = "ଭଏସ୍ AI",
            navActivity = "ଲଗ୍",
            navLiveAi = "ଲାଇଭ୍ AI",
            navRules = "ନିୟମ",
            shieldArmed = "ସକ୍ରିୟ",
            shieldStandby = "ବନ୍ଦ",
            activateShield = "ବିଜି ସିଲ୍ଡ ଚାଲୁ କରନ୍ତୁ",
            disarmShield = "ସିଲ୍ଡ ବନ୍ଦ କରନ୍ତୁ",
            talkToAi = "AI ସହ କଥା ହୁଅନ୍ତୁ",
            stopListening = "ଶୁଣିବା ବନ୍ଦ କରନ୍ତୁ",
            voiceStudioTitle = "AI ଭଏସ୍ ଆସିଷ୍ଟାଣ୍ଟ",
            voiceStudioSubtitle = "କଥା କହି କଲ୍, ମେସେଜ୍ ଓ ଭାଷା ନିୟନ୍ତ୍ରଣ କରନ୍ତୁ",
            speakGreeting = "କଲ୍ ଗ୍ରୀଟିଂ ଶୁଣନ୍ତୁ",
            playBriefing = "ଭଏସ୍ ବ୍ରିଫିଂ"
        )

        AssistantLanguage.BENGALI -> LocalizedUiCopy(
            navShield = "শিল্ড",
            navVoice = "ভয়েস AI",
            navActivity = "লগ",
            navLiveAi = "লাইভ AI",
            navRules = "নিয়ম",
            shieldArmed = "সক্রিয়",
            shieldStandby = "বন্ধ",
            activateShield = "বিজি শিল্ড চালু করুন",
            disarmShield = "শিল্ড বন্ধ করুন",
            talkToAi = "AI-এর সাথে কথা বলুন",
            stopListening = "শোনা বন্ধ করুন",
            voiceStudioTitle = "AI ভয়েস অ্যাসিস্ট্যান্ট",
            voiceStudioSubtitle = "ভয়েস দিয়ে কল, মেসেজ ও ভাষা নিয়ন্ত্রণ করুন",
            speakGreeting = "গ্রিটিং শুনুন",
            playBriefing = "ভয়েস ব্রিফিং"
        )

        AssistantLanguage.TAMIL -> LocalizedUiCopy(
            navShield = "கவசம்",
            navVoice = "குரல் AI",
            navActivity = "பதிவு",
            navLiveAi = "நேரலை AI",
            navRules = "விதிகள்",
            shieldArmed = "செயலில்",
            shieldStandby = "நிறுத்தம்",
            activateShield = "பிஸி கவசத்தை இயக்கு",
            disarmShield = "கவசத்தை நிறுத்து",
            talkToAi = "AI உடன் பேசு",
            stopListening = "கேட்பதை நிறுத்து",
            voiceStudioTitle = "AI குரல் உதவியாளர்",
            voiceStudioSubtitle = "குரல் மூலம் அழைப்புகள் & செய்திகளை கட்டுப்படுத்துங்கள்",
            speakGreeting = "வாழ்த்து கேளுங்கள்",
            playBriefing = "குரல் சுருக்கம்"
        )

        AssistantLanguage.TELUGU -> LocalizedUiCopy(
            navShield = "షీల్డ్",
            navVoice = "వాయిస్ AI",
            navActivity = "లాగ్",
            navLiveAi = "లైవ్ AI",
            navRules = "నియమాలు",
            shieldArmed = "సక్రియం",
            shieldStandby = "ఆఫ్",
            activateShield = "బిజీ షీల్డ్ ఆన్ చేయండి",
            disarmShield = "షీల్డ్ ఆఫ్ చేయండి",
            talkToAi = "AI తో మాట్లాడండి",
            stopListening = "వినడం ఆపండి",
            voiceStudioTitle = "AI వాయిస్ అసిస్టెంట్",
            voiceStudioSubtitle = "వాయిస్ ద్వారా కాల్స్, మెసేజ్‌లు & భాషను నియంత్రించండి",
            speakGreeting = "గ్రీటింగ్ వినండి",
            playBriefing = "వాయిస్ బ్రీఫింగ్"
        )

        AssistantLanguage.SPANISH -> LocalizedUiCopy(
            navShield = "Escudo",
            navVoice = "Voz AI",
            navActivity = "Registro",
            navLiveAi = "AI Vivo",
            navRules = "Reglas",
            shieldArmed = "ACTIVO",
            shieldStandby = "PAUSA",
            activateShield = "Activar Escudo Ocupado",
            disarmShield = "Desactivar Escudo",
            talkToAi = "Hablar con AI",
            stopListening = "Dejar de escuchar",
            voiceStudioTitle = "Asistente de Voz AI",
            voiceStudioSubtitle = "Controla llamadas, mensajes e idioma con tu voz",
            speakGreeting = "Escuchar Saludo",
            playBriefing = "Resumen de Voz"
        )

        AssistantLanguage.FRENCH -> LocalizedUiCopy(
            navShield = "Bouclier",
            navVoice = "Voix IA",
            navActivity = "Journal",
            navLiveAi = "IA Direct",
            navRules = "Règles",
            shieldArmed = "ACTIF",
            shieldStandby = "VEILLE",
            activateShield = "Activer le Bouclier",
            disarmShield = "Désactiver le Bouclier",
            talkToAi = "Parler à l'IA",
            stopListening = "Arrêter l'écoute",
            voiceStudioTitle = "Assistant Vocal IA",
            voiceStudioSubtitle = "Contrôlez vos appels, messages et langue à la voix",
            speakGreeting = "Écouter l'Accueil",
            playBriefing = "Briefing Vocal"
        )

        AssistantLanguage.GERMAN -> LocalizedUiCopy(
            navShield = "Schutz",
            navVoice = "Sprach-KI",
            navActivity = "Verlauf",
            navLiveAi = "Live-KI",
            navRules = "Regeln",
            shieldArmed = "AKTIV",
            shieldStandby = "AUS",
            activateShield = "Besetzt-Schutz aktivieren",
            disarmShield = "Schutz deaktivieren",
            talkToAi = "Mit KI sprechen",
            stopListening = "Aufnahme stoppen",
            voiceStudioTitle = "KI-Sprachassistent",
            voiceStudioSubtitle = "Anrufe, Nachrichten und Sprache per Stimme steuern",
            speakGreeting = "Ansage anhören",
            playBriefing = "Sprach-Briefing"
        )

        AssistantLanguage.ARABIC -> LocalizedUiCopy(
            navShield = "الدرع",
            navVoice = "صوت AI",
            navActivity = "السجل",
            navLiveAi = "تجربة AI",
            navRules = "القواعد",
            shieldArmed = "مفعّل",
            shieldStandby = "متوقف",
            activateShield = "تفعيل وضع الانشغال",
            disarmShield = "إيقاف الدرع",
            talkToAi = "تحدث مع المساعد",
            stopListening = "إيقاف الاستماع",
            voiceStudioTitle = "المساعد الصوتي الذكي",
            voiceStudioSubtitle = "تحكم بالمكالمات والرسائل واللغة بصوتك",
            speakGreeting = "سماع التحية",
            playBriefing = "ملخص صوتي"
        )

        AssistantLanguage.PORTUGUESE -> LocalizedUiCopy(
            navShield = "Escudo",
            navVoice = "Voz IA",
            navActivity = "Registro",
            navLiveAi = "IA Vivo",
            navRules = "Regras",
            shieldArmed = "ATIVO",
            shieldStandby = "PAUSA",
            activateShield = "Ativar Modo Ocupado",
            disarmShield = "Desativar Escudo",
            talkToAi = "Falar com a IA",
            stopListening = "Parar de ouvir",
            voiceStudioTitle = "Assistente de Voz IA",
            voiceStudioSubtitle = "Controle chamadas, mensagens e idioma por voz",
            speakGreeting = "Ouvir Saudação",
            playBriefing = "Resumo por Voz"
        )

        AssistantLanguage.JAPANESE -> LocalizedUiCopy(
            navShield = "シールド",
            navVoice = "音声AI",
            navActivity = "履歴",
            navLiveAi = "ライブAI",
            navRules = "ルール",
            shieldArmed = "稼働中",
            shieldStandby = "待機",
            activateShield = "ビジーシールドを有効化",
            disarmShield = "シールドを解除",
            talkToAi = "AIに話しかける",
            stopListening = "聞き取り停止",
            voiceStudioTitle = "AI音声アシスタント",
            voiceStudioSubtitle = "声で通話・メッセージ・言語を操作",
            speakGreeting = "応答音声を聞く",
            playBriefing = "音声ブリーフィング"
        )

        else -> LocalizedUiCopy(
            navShield = "Shield",
            navVoice = "Voice",
            navActivity = "Activity",
            navLiveAi = "Live AI",
            navRules = "Rules",
            shieldArmed = "ARMED",
            shieldStandby = "OFF",
            activateShield = "Activate Busy Shield",
            disarmShield = "Disarm Shield",
            talkToAi = "Talk to AI",
            stopListening = "Stop Listening",
            voiceStudioTitle = "AI Voice Assistant",
            voiceStudioSubtitle = "Speak naturally to control calls, replies & languages",
            speakGreeting = "Speak Greeting",
            playBriefing = "Voice Briefing"
        )
    }
}
