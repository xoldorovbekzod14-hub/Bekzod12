package uz.jony.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.telephony.SmsManager
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.concurrent.thread

private const val SPEECH = 1
private const val PERMISSIONS = 2

class MainActivity : Activity() {
    private lateinit var status: TextView
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            text = "Salom, men Jony!\n\nMasalan:\n" +
                "Alisherga qo'ng'iroq qil\n" +
                "Alisherga sms yoz men kechikaman\n" +
                "Telegramni och\n" +
                "YouTube'da futbol qidir"
        }
        val speak = Button(this).apply {
            text = "🎤 Gapiring"
            textSize = 24f
            setOnClickListener { listen() }
        }
        val input = EditText(this).apply { hint = "Yoki buyruqni yozing" }
        val run = Button(this).apply {
            text = "Bajar"
            setOnClickListener { execute(input.text.toString()) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(speak)
            addView(input)
            addView(run)
            addView(Button(this@MainActivity).apply {
                text = "AI kaliti"
                setOnClickListener { askKey() }
            })
        })

        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) tts?.language = Locale.forLanguageTag("uz-UZ")
        }

        requestPermissions(
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS
            ), PERMISSIONS
        )
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    private fun say(message: String) {
        status.text = message
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jony")
    }

    private fun allowed(permission: String) =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Buyruqni ayting")
        try {
            startActivityForResult(intent, SPEECH)
        } catch (e: Exception) {
            say("Ovozni tanish xizmati topilmadi. Google ilovasini o'rnating.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SPEECH || resultCode != RESULT_OK) return
        data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { execute(it) }
    }

    private fun prefs() = getSharedPreferences("jony", MODE_PRIVATE)

    private fun askKey() {
        val field = EditText(this).apply {
            hint = "Gemini API kaliti"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("AI kaliti")
            .setView(field)
            .setPositiveButton("Saqlash") { _, _ ->
                prefs().edit().putString("key", field.text.toString().trim()).apply()
                say("Kalit saqlandi")
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun execute(text: String) {
        if (text.isBlank()) return
        val local = parse(text)
        val key = prefs().getString("key", "").orEmpty()
        if (local != Command.Unknown || key.isEmpty()) {
            perform(local, text)
            return
        }
        status.text = "O'ylayapman..."
        thread {
            val command = try {
                askAi(key, text)
            } catch (e: Exception) {
                Command.Answer("AI bilan bog'lanib bo'lmadi. Internetni tekshiring.")
            }
            runOnUiThread { if (!isFinishing && !isDestroyed) perform(command, text) }
        }
    }

    private fun perform(command: Command, text: String) {
        when (command) {
            is Command.Answer -> say(command.text)
            is Command.Call -> withNumber(command.who) { name, number -> confirmCall(name, number) }
            is Command.Sms -> withNumber(command.who) { name, number -> confirmSms(name, number, command.text) }
            is Command.Open -> open(command.app)
            is Command.YoutubeSearch -> start(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(command.query))
                ).setPackage("com.google.android.youtube")
            )
            Command.Unknown -> say("Tushunmadim: $text")
        }
    }

    private fun open(app: String) {
        val pkg = when (app) {
            "telegram" -> "org.telegram.messenger"
            "instagram" -> "com.instagram.android"
            else -> "com.google.android.youtube"
        }
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) say("Bu ilova telefonda topilmadi") else start(intent)
    }

    private fun start(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            say("Ochib bo'lmadi")
        }
    }

    // Faqat oddiy telefon raqamlari: USSD kodlar va qisqa (bank) raqamlar rad etiladi
    private fun safeNumber(number: String) =
        '*' !in number && '#' !in number && number.count { it.isDigit() } >= 7

    private fun withNumber(who: String, action: (String, String) -> Unit) {
        val typed = who.filter { it.isDigit() || it in "+*#" }
        if (who.none { it.isLetter() }) {
            if (safeNumber(typed)) action(typed, typed) else say("Bu raqamga ruxsat yo'q")
            return
        }
        if (!allowed(Manifest.permission.READ_CONTACTS)) {
            say("Kontaktlarga ruxsat bering")
            return
        }
        val found = mutableListOf<Pair<String, String>>()
        contentResolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                if (name.contains(who, ignoreCase = true) && safeNumber(number)) {
                    found.add(name to number.filter { it.isDigit() || it == '+' })
                }
            }
        }
        val exact = found.filter { it.first.equals(who, ignoreCase = true) }
        val list = exact.ifEmpty { found }.distinctBy { it.second }
        when (list.size) {
            0 -> say("$who kontaktlarda topilmadi")
            1 -> action(list[0].first, list[0].second)
            else -> AlertDialog.Builder(this)
                .setTitle("Qaysi biri?")
                .setItems(list.map { "${it.first}: ${it.second}" }.toTypedArray()) { _, i ->
                    action(list[i].first, list[i].second)
                }
                .show()
        }
    }

    private fun confirm(question: String, onYes: () -> Unit) {
        say(question)
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton("Ha") { _, _ -> onYes() }
            .setNegativeButton("Yo'q", null)
            .show()
    }

    private fun confirmCall(name: String, number: String) =
        confirm("$name ($number) ga qo'ng'iroq qilaymi?") {
            val action = if (allowed(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
            start(Intent(action, Uri.fromParts("tel", number, null)))
        }

    private fun confirmSms(name: String, number: String, text: String) =
        confirm("$name ($number) ga yuboraymi?\n\n$text") {
            if (allowed(Manifest.permission.SEND_SMS)) {
                @Suppress("DEPRECATION")
                val sms = SmsManager.getDefault()
                sms.sendMultipartTextMessage(number, null, sms.divideMessage(text), null, null)
                say("SMS yuborishga topshirildi")
            } else {
                // Ruxsat bo'lmasa, SMS ilovasini tayyor matn bilan ochamiz
                start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", text))
            }
        }
}
