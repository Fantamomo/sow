package com.fantamomo.sow.server.http.slack

import com.fantamomo.sow.slack.model.*
import io.ktor.http.*
import kotlinx.serialization.json.*

/**
 * A slash command: the form Slack posts to the command's Request URL.
 * Answer within 3 seconds; later answers go to [responseUrl] (up to 5 times within 30 minutes).
 */
class SlackCommand(
    /** With the slash, e.g. `/sow`. */
    val command: String,
    /** Everything after the command. Empty if there was nothing. */
    val text: String,
    val userId: UserId,
    val userName: String?,
    val teamId: TeamId,
    val teamDomain: String?,
    val enterpriseId: EnterpriseId?,
    val enterpriseName: String?,
    val channelId: ChannelId?,
    val channelName: String?,
    val apiAppId: AppId?,
    val isEnterpriseInstall: Boolean,
    val responseUrl: String?,
    val triggerId: String?,
    val raw: Parameters,
) {
    override fun toString(): String = "SlackCommand($command, user=$userId, team=$teamId)"

    companion object {
        /** Null if a field every command has is missing or not valid. */
        fun from(form: Parameters): SlackCommand? {
            return SlackCommand(
                command = form["command"]?.takeIf { it.startsWith('/') } ?: return null,
                text = form["text"].orEmpty(),
                userId = form["user_id"]?.let(::userIdOrNull) ?: return null,
                userName = form["user_name"],
                teamId = form["team_id"]?.let(::teamIdOrNull) ?: return null,
                teamDomain = form["team_domain"],
                enterpriseId = form["enterprise_id"]?.let(::enterpriseIdOrNull),
                enterpriseName = form["enterprise_name"],
                channelId = form["channel_id"]?.let(::channelIdOrNull),
                channelName = form["channel_name"],
                apiAppId = form["api_app_id"]?.let(::appIdOrNull),
                isEnterpriseInstall = form["is_enterprise_install"] == "true",
                responseUrl = form["response_url"]?.ifEmpty { null },
                triggerId = form["trigger_id"]?.ifEmpty { null },
                raw = form,
            )
        }
    }
}

sealed class SlackInteraction(val raw: JsonObject) {
    val type: String get() = raw.string("type").orEmpty()

    val teamId: TeamId? get() = (raw.obj("team")?.string("id") ?: raw.string("team_id"))?.let(::teamIdOrNull)
    val enterpriseId: EnterpriseId?
        get() = (raw.obj("enterprise")?.string("id") ?: raw.string("enterprise_id"))?.let(::enterpriseIdOrNull)
    val userId: UserId? get() = (raw.obj("user")?.string("id") ?: raw.string("user_id"))?.let(::userIdOrNull)
    val userName: String? get() = raw.obj("user")?.let { it.string("username") ?: it.string("name") }
    val apiAppId: AppId? get() = raw.string("api_app_id")?.let(::appIdOrNull)
    val isEnterpriseInstall: Boolean get() = raw.bool("is_enterprise_install") ?: false

    val triggerId: String? get() = raw.string("trigger_id")

    open val responseUrl: String? get() = raw.string("response_url")

    open val channelId: ChannelId? get() = raw.obj("channel")?.string("id")?.let(::channelIdOrNull)

    override fun toString(): String = "${javaClass.simpleName}(user=$userId, team=$teamId)"

    /** A button, select, date picker, ... in a message, modal or App Home. Answer with [SlackAck.Empty]. */
    class BlockActions(raw: JsonObject) : SlackInteraction(raw) {
        val actions: List<SlackBlockAction>
            get() = raw.array("actions").orEmpty().mapNotNull { (it as? JsonObject)?.let(::SlackBlockAction) }

        val container: JsonObject? get() = raw.obj("container")
        val message: JsonObject? get() = raw.obj("message")
        val messageTs: SlackTs? get() = (container?.string("message_ts") ?: message?.string("ts"))?.let(::tsOrNull)

        val view: JsonObject? get() = raw.obj("view")

        val state: JsonObject? get() = raw.obj("state")?.obj("values") ?: view?.obj("state")?.obj("values")
    }

    /** An external select asks for options while the user types. Answer with [SlackAck.options]. */
    class BlockSuggestion(raw: JsonObject) : SlackInteraction(raw) {
        val actionId: String get() = raw.string("action_id").orEmpty()
        val blockId: String get() = raw.string("block_id").orEmpty()

        /** What the user typed so far. */
        val value: String get() = raw.string("value").orEmpty()
        val view: JsonObject? get() = raw.obj("view")
    }

    /**
     * A modal was submitted. Answer [SlackAck.Empty] to close it, or [SlackAck.viewErrors],
     * [SlackAck.viewUpdate], [SlackAck.viewPush], [SlackAck.viewClear].
     */
    class ViewSubmission(raw: JsonObject) : SlackInteraction(raw) {
        val view: JsonObject get() = raw.obj("view") ?: JsonObject(emptyMap())
        val viewId: String? get() = view.string("id")
        val callbackId: String? get() = view.string("callback_id")
        val privateMetadata: String? get() = view.string("private_metadata")

        val state: JsonObject get() = view.obj("state")?.obj("values") ?: JsonObject(emptyMap())

        val responseUrls: List<JsonObject> get() = raw.array("response_urls").orEmpty().filterIsInstance<JsonObject>()
        override val responseUrl: String? get() = responseUrls.firstOrNull()?.string("response_url")
    }

    /** A modal with `notify_on_close` was closed (or the whole stack, then [isCleared]). */
    class ViewClosed(raw: JsonObject) : SlackInteraction(raw) {
        val view: JsonObject get() = raw.obj("view") ?: JsonObject(emptyMap())
        val callbackId: String? get() = view.string("callback_id")
        val isCleared: Boolean get() = raw.bool("is_cleared") ?: false
    }

    /** A global shortcut (lightning menu, search). Open a modal with [triggerId]. */
    class Shortcut(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
    }

    /** A message shortcut (a message's more options menu). Slack calls it `message_action`. */
    class MessageShortcut(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
        val message: JsonObject? get() = raw.obj("message")
        val messageTs: SlackTs? get() = (raw.string("message_ts") ?: message?.string("ts"))?.let(::tsOrNull)
    }

    /**
     * Legacy: a button or menu in a message attachment. Answer with [SlackAck.Empty], or a message
     * ([SlackAck.replaceOriginal]) that replaces the original.
     */
    class InteractiveMessage(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
        val actions: List<JsonObject> get() = raw.array("actions").orEmpty().mapNotNull { it as? JsonObject }
        val messageTs: SlackTs? get() = raw.string("message_ts")?.let(::tsOrNull)
        val originalMessage: JsonObject? get() = raw.obj("original_message")
    }

    /** Legacy dialog submitted. Answer [SlackAck.Empty] to close it, or [SlackAck.dialogErrors]. */
    class DialogSubmission(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
        val submission: Map<String, String?>
            get() = raw.obj("submission").orEmpty()
                .mapValues { (it.value as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content }
        val state: String? get() = raw.string("state")
    }

    /** Legacy dialog cancelled (only with `notify_on_cancel`). */
    class DialogCancellation(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
        val state: String? get() = raw.string("state")
    }

    /** Legacy dialog asks for select options. Answer with [SlackAck.dialogOptions]. */
    class DialogSuggestion(raw: JsonObject) : SlackInteraction(raw) {
        val callbackId: String get() = raw.string("callback_id").orEmpty()
        val name: String get() = raw.string("name").orEmpty()
        val value: String get() = raw.string("value").orEmpty()
    }

    /** A kind this server does not know (e.g. the retired `workflow_step_edit`). Answer [SlackAck.Empty]. */
    class Other(raw: JsonObject) : SlackInteraction(raw)

    /** Asks for options; Slack expects them as the answer, also when there are none. */
    val isSuggestion: Boolean get() = this is BlockSuggestion || this is DialogSuggestion

    /** The answer that does nothing: no options for a suggestion, else [SlackAck.Empty]. */
    val emptyAck: SlackAck
        get() = when (this) {
            is BlockSuggestion -> SlackAck.options(emptyList())
            is DialogSuggestion -> SlackAck.dialogOptions(emptyList())
            else -> SlackAck.Empty
        }

    companion object {
        fun from(payload: JsonObject): SlackInteraction = when (payload.string("type")) {
            "block_actions" -> BlockActions(payload)
            "block_suggestion" -> BlockSuggestion(payload)
            "view_submission" -> ViewSubmission(payload)
            "view_closed" -> ViewClosed(payload)
            "shortcut" -> Shortcut(payload)
            "message_action" -> MessageShortcut(payload)
            "interactive_message" -> InteractiveMessage(payload)
            "dialog_submission" -> DialogSubmission(payload)
            "dialog_cancellation" -> DialogCancellation(payload)
            "dialog_suggestion" -> DialogSuggestion(payload)
            else -> Other(payload)
        }
    }
}

/** One element of [SlackInteraction.BlockActions.actions]. */
class SlackBlockAction(val raw: JsonObject) {
    val actionId: String get() = raw.string("action_id").orEmpty()
    val blockId: String get() = raw.string("block_id").orEmpty()

    /** `button`, `static_select`, `datepicker`, ... */
    val type: String get() = raw.string("type").orEmpty()

    /** A button's value. Selects, pickers and inputs put theirs in other fields: read [raw]. */
    val value: String? get() = raw.string("value")
    val selectedValue: String? get() = raw.obj("selected_option")?.string("value")

    override fun toString(): String = "SlackBlockAction($type, $actionId)"
}

/** The immediate answer to a command or interaction: Slack waits up to 3 seconds for it. */
sealed interface SlackAck {
    /** 200 with no body: received. Closes a submitted modal or dialog. */
    data object Empty : SlackAck

    /** Plain text, for commands: shown to the user only. */
    class Text(val text: String) : SlackAck

    class Json(val body: JsonObject) : SlackAck {
        override fun toString(): String = "SlackAck.Json($body)"
    }

    enum class ResponseType(val value: String) {
        EPHEMERAL("ephemeral"),
        IN_CHANNEL("in_channel")
    }

    /** A label and a value for a select. [description] is shown below the label (block kit only). */
    class Option(val text: String, val value: String, val description: String? = null)

    companion object {
        /** A message to a command or `response_url`. [blocks] are Block Kit blocks; [text] is the fallback. */
        fun message(
            text: String,
            responseType: ResponseType = ResponseType.EPHEMERAL,
            blocks: JsonArray? = null
        ): SlackAck = Json(
            buildJsonObject {
                put("response_type", responseType.value)
                put("text", text)
                if (blocks != null) put("blocks", blocks)
            }
        )

        fun ephemeral(text: String, blocks: JsonArray? = null) = message(text, ResponseType.EPHEMERAL, blocks)

        fun inChannel(text: String, blocks: JsonArray? = null) = message(text, ResponseType.IN_CHANNEL, blocks)

        /** Legacy interactive messages: replaces the message the button was in. */
        fun replaceOriginal(text: String, blocks: JsonArray? = null): SlackAck = Json(
            buildJsonObject {
                put("replace_original", true)
                put("text", text)
                if (blocks != null) put("blocks", blocks)
            }
        )

        /** Keeps the modal open and shows errors below inputs: `block_id -> message`. */
        fun viewErrors(errors: Map<String, String>): SlackAck = Json(
            buildJsonObject {
                put("response_action", "errors")
                put("errors", buildJsonObject { errors.forEach { (block, message) -> put(block, message) } })
            }
        )

        fun viewUpdate(view: JsonObject): SlackAck = Json(buildJsonObject {
            put("response_action", "update")
            put("view", view)
        })

        fun viewPush(view: JsonObject): SlackAck = Json(buildJsonObject {
            put("response_action", "push")
            put("view", view)
        })

        fun viewClear(): SlackAck = Json(buildJsonObject { put("response_action", "clear") })

        /** For [SlackInteraction.BlockSuggestion]: at most 100 options. */
        fun options(options: List<Option>): SlackAck = Json(buildJsonObject {
            put("options", options.toBlockOptions())
        })

        /** For [SlackInteraction.BlockSuggestion], grouped: label -> options. */
        fun optionGroups(groups: Map<String, List<Option>>): SlackAck = Json(buildJsonObject {
            put("option_groups", buildJsonArray {
                groups.forEach { [label, options] ->
                    add(buildJsonObject {
                        put("label", plainText(label))
                        put("options", options.toBlockOptions())
                    })
                }
            })
        })

        /** For [SlackInteraction.DialogSuggestion]. */
        fun dialogOptions(options: List<Option>): SlackAck = Json(buildJsonObject {
            put("options", buildJsonArray {
                options.forEach { add(buildJsonObject { put("label", it.text); put("value", it.value) }) }
            })
        })

        /** Keeps a legacy dialog open with errors: field name -> message. */
        fun dialogErrors(errors: Map<String, String>): SlackAck = Json(buildJsonObject {
            put("errors", buildJsonArray {
                errors.forEach { [name, error] -> add(buildJsonObject { put("name", name); put("error", error) }) }
            })
        })

        private fun List<Option>.toBlockOptions() = buildJsonArray {
            forEach { option ->
                add(buildJsonObject {
                    put("text", plainText(option.text))
                    put("value", option.value)
                    if (option.description != null) put("description", plainText(option.description))
                })
            }
        }

        private fun plainText(text: String) = buildJsonObject {
            put("type", "plain_text")
            put("text", text)
        }
    }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

private fun <T> idOrNull(value: String, create: (String) -> T): T? = try {
    create(value)
} catch (_: IllegalArgumentException) {
    null
}

internal fun userIdOrNull(value: String) = idOrNull(value, ::UserId)
internal fun teamIdOrNull(value: String) = idOrNull(value, ::TeamId)
internal fun enterpriseIdOrNull(value: String) = idOrNull(value, ::EnterpriseId)
internal fun channelIdOrNull(value: String) = idOrNull(value, ::ChannelId)
internal fun appIdOrNull(value: String) = idOrNull(value, ::AppId)
internal fun tsOrNull(value: String) = idOrNull(value, ::SlackTs)
