package uz.jony.app

sealed class Command {
    data class Call(val who: String) : Command()
    data class Sms(val who: String, val text: String) : Command()
    data class Open(val app: String) : Command()
    data class YoutubeSearch(val query: String) : Command()
    data class Answer(val text: String) : Command()
    object Unknown : Command()
}

fun parse(input: String): Command {
    val s = input.trim()
        .replace(Regex("[‘’ʻʼ`´]"), "'")
        .trimEnd('.', '!', '?')

    fun match(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(s)

    // "Alisherga sms yoz men kechikaman"
    match("(?:jony[, ]+)?(.+?)\\s*ga\\s+(?:sms|xabar)\\s+(?:yoz|yubor|jo'nat)(?:ing)?[:,]?\\s+(.+)")
        ?.let { return Command.Sms(it.groupValues[1].trim(), it.groupValues[2].trim()) }

    // "Alisherga qo'ng'iroq qil" / "Alisherga telefon qil"
    match("(?:jony[, ]+)?(.+?)\\s*(?:ga|ka|qa)\\s+(?:qo'ng'iroq|telefon|tel)\\s+qil(?:ing)?")
        ?.let { return Command.Call(it.groupValues[1].trim()) }

    // "YouTube'da futbol qidir"
    match("(?:jony[, ]+)?(?:youtube|yutub|yutup)'?da\\s+(.+?)\\s+(?:qidir|top|qo'y)(?:ing)?")
        ?.let { return Command.YoutubeSearch(it.groupValues[1].trim()) }

    // "Telegramni och"
    match("(?:jony[, ]+)?(telegram|instagram|youtube|yutub|yutup)(?:'?ni)?\\s+och(?:ing)?")
        ?.let { return Command.Open(it.groupValues[1].lowercase()) }

    return Command.Unknown
}
