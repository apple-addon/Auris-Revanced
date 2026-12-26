package com.music.bitchord.data.account

import com.music.bitchord.data.account.TurnKeeper.Answer
import com.music.bitchord.data.account.TurnKeeper.Taken
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/** What the server says about who plays, in the app's own terms. */
internal object TurnAnswers {
    /** "May this device go on?" */
    fun answer(code: Int, body: String): Answer {
        if (code == 402) return question(body)?.let(Answer::Theirs) ?: Answer.Failed
        if (code == 403) return Answer.Stranger
        if (code != 200) return Answer.Failed
        val said = parsed(body) ?: return Answer.Mine
        if (said.optBoolean("mine", true)) return Answer.Mine
        // "Another device" is the server's word for one without a name; the app has its own, in three languages.
        val by = said.text("by")
        // With a name somebody stopped this device; without one there is no room for it.
        if (by.isNotEmpty() && Refusal.of(said.text("code")) == Refusal.OTHER_PLACE) return Answer.Theirs(TurnQuestion.Moved)
        return Answer.Theirs(question(said) ?: TurnQuestion.Over(by.takeUnless { it == "Another device" }.orEmpty()))
    }

    /** "This device plays from now on." */
    fun taken(code: Int, body: String): Taken = when (code) {
        in 200..299 -> Taken.Done
        429 -> Taken.Wait(runCatching { kotlin.math.ceil(JSONObject(body).getDouble("wait")).toInt() }.getOrDefault(15))
        // 409: the one to be stopped had stopped by itself, and somebody else is there now.
        409 -> playing(body)?.let { Taken.Refused(TurnQuestion.Full(it, again = true)) } ?: Taken.Failed
        402 -> question(body)?.let(Taken::Refused) ?: Taken.Failed
        403 -> Taken.Stranger
        else -> Taken.Failed
    }

    /** From the body of a refusal; null when it is about something else, an ended plan for one. */
    fun question(body: String): TurnQuestion? = parsed(body)?.let(::question)

    /** The same without using up [response]. */
    fun question(response: Response): TurnQuestion? =
        runCatching { response.peekBody(16_384).string() }.getOrNull()?.let(::question)

    /** The answer to "who plays now?". */
    fun playing(body: String): List<PlayingDevice>? = parsed(body)?.optJSONArray("playing")?.let(::devices)

    private fun question(said: JSONObject): TurnQuestion? = when (Refusal.of(said.text("code"))) {
        Refusal.THREE_PLAYING -> TurnQuestion.Full(devices(said.optJSONArray("playing") ?: JSONArray()))
        Refusal.OTHER_PLACE -> TurnQuestion.Elsewhere
        else -> null
    }

    /** Two players of one name are told apart by a number, in the order the server names them. */
    private fun devices(list: JSONArray): List<PlayingDevice> {
        val all = (0 until list.length()).mapNotNull(list::optJSONObject).map {
            PlayingDevice(it.text("id"), it.text("name").ifEmpty { it.text("app") }.take(60), it.text("app").take(40))
        }.filter { it.id.isNotEmpty() }
        return all.mapIndexed { at, one ->
            one.copy(nth = 1 + all.take(at).count { it.name == one.name && it.app == one.app })
        }
    }

    private fun parsed(body: String): JSONObject? = runCatching { JSONObject(body) }.getOrNull()

    private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name).trim()
}
