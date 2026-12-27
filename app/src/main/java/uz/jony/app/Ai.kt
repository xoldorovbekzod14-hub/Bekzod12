package uz.jony.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val MODEL = "gemini-3.5-flash-lite"

private val PROMPT = """
Sen Jony ismli o'zbekcha ovozli yordamchisan. Foydalanuvchi gapini quyidagi JSON ko'rinishlaridan biriga aylantir:
{"action":"call","who":"kontakt ismi yoki raqam"}
{"action":"sms","who":"kontakt ismi yoki raqam","text":"xabar matni"}
{"action":"open","app":"telegram | instagram | youtube"}
{"action":"youtube","query":"qidiruv so'zi"}
{"action":"answer","text":"qisqa javob"}
Ismdan "ga", "ka", "qa" qo'shimchasini olib tashla. Raqam yoki ismni o'zingdan to'qima.
Bank, karta, pul o'tkazmasi yoki boshqa ilovalarga oid so'rov bo'lsa, "answer" bilan rad et.
Savol yoki suhbat bo'lsa, "answer" bilan o'zbek tilida qisqa javob ber.
""".trimIndent()

/** Tarmoq so'rovi: asosiy oqimda chaqirmang. */
fun askAi(key: String, input: String): Command {
    fun part(text: String) = JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", text)))

    val body = JSONObject()
        .put("systemInstruction", part(PROMPT))
        .put("contents", org.json.JSONArray().put(part(input).put("role", "user")))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

    val connection = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
        .openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("x-goog-api-key", key)
        connection.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = connection.responseCode
        if (code != 200) {
            return Command.Answer(
                when (code) {
                    400, 401, 403 -> "AI kaliti qabul qilinmadi. Kalitni tekshiring."
                    429 -> "Bepul limit tugadi. Birozdan keyin urinib ko'ring."
                    else -> "AI xizmatida xato: $code"
                }
            )
        }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        val result = JSONObject(
            JSONObject(response).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        )
        fun field(name: String) = result.optString(name).trim()

        return when (field("action")) {
            "call" -> Command.Call(field("who")).takeIf { it.who.isNotEmpty() }
            "sms" -> Command.Sms(field("who"), field("text")).takeIf { it.who.isNotEmpty() && it.text.isNotEmpty() }
            "open" -> Command.Open(field("app")).takeIf { it.app in listOf("telegram", "instagram", "youtube") }
            "youtube" -> Command.YoutubeSearch(field("query")).takeIf { it.query.isNotEmpty() }
            "answer" -> Command.Answer(field("text")).takeIf { it.text.isNotEmpty() }
            else -> null
        } ?: Command.Unknown
    } finally {
        connection.disconnect()
    }
}
