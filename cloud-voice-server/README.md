# QuietRelay Cloud AI Voice Server (Twilio + Gemini)

This server lets callers **hear QuietRelay AI 100% clearly directly over the telephone network**, bypassing Android's hardware Echo Cancellation (AEC).

## Quick Setup (3 Steps)

### 1. Deploy this folder for free (Render / Railway / Cloud Run)
1. Push your GitHub repository.
2. Go to [Render.com](https://render.com) -> **New +** -> **Web Service** -> select your GitHub repo.
3. Set **Root Directory** to `cloud-voice-server`, **Build Command** to `npm install`, **Start Command** to `npm start`.
4. Add Environment Variables:
   - `GEMINI_API_KEY`: Your Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey)
   - `QUIETRELAY_SYNC_KEY`: Any password you choose (enter the exact same key in QuietRelay Android -> Rules)
   - `TWILIO_AUTH_TOKEN` *(optional)*: Your Twilio Auth Token for strict webhook signature verification
5. Deploy and copy your live HTTPS URL (e.g. `https://quietrelay-voice.onrender.com`).

### 2. Connect Your Twilio Phone Number
1. Create a free/paid account on [Twilio](https://www.twilio.com/) and get a Voice-capable phone number.
2. Open **Phone Numbers -> Active Numbers -> your number -> Voice Configuration**.
3. Under **A call comes in**, choose **Webhook**, paste:
   `https://YOUR-SERVER-URL/twilio/voice` (`HTTP POST`) and save.

### 3. Activate Forwarding in QuietRelay Android App
1. Open **QuietRelay -> Rules -> CLOUD AI CALL FORWARDING**.
2. Enter your **Twilio Phone Number** and **Cloud Voice Server URL** (plus your **Sync Key**), then tap **Save & Sync**.
3. Tap **Activate (`*61*`)** -> choose **SIM 1** or **SIM 2** in the phone dialer and press Call.
4. Done! Whenever you don't pick up a call, your carrier forwards it to Twilio, Gemini talks directly on the phone line in your chosen language, and QuietRelay syncs the caller's exact purpose into your Activity log & Notifications.
5. Tap **Turn Off (`##002#`)** anytime to cancel call forwarding.
