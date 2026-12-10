package com.muyuchat.mca.agent.workflow

import com.muyuchat.core.agent.contract.AgentToolSideEffect
import com.muyuchat.core.agent.runtime.validation.AgentV1ToolSpecs

/**
 * Stable, content-free workflow error codes.
 *
 * The code is part of the UI/port contract; the developer-facing message may contain a bounded
 * schema detail, while [AgentWorkflowException.safeMessage] is the only text a page may render.
 */
object AgentWorkflowErrorCodes {
    const val RECIPE_INVALID = "WORKFLOW_RECIPE_INVALID"
    const val UNSUPPORTED_SCHEMA = "WORKFLOW_UNSUPPORTED_SCHEMA"
    const val DUPLICATE_ID = "WORKFLOW_DUPLICATE_ID"
    const val VERSION_CONFLICT = "WORKFLOW_VERSION_CONFLICT"
    const val NOT_FOUND = "WORKFLOW_NOT_FOUND"
    const val ARCHIVED = "WORKFLOW_ARCHIVED"
    const val REVOKED = "WORKFLOW_REVOKED"
    const val STORE_FAILURE = "WORKFLOW_STORE_FAILURE"
    const val STORE_CORRUPT = "WORKFLOW_STORE_CORRUPT"
    const val LIMIT_EXCEEDED = "WORKFLOW_LIMIT_EXCEEDED"
    const val NETWORK_POLICY_UNSUPPORTED = "WORKFLOW_NETWORK_POLICY_UNSUPPORTED"
    const val WRITE_TOOL_NOT_ALLOWED = "WORKFLOW_WRITE_TOOL_NOT_ALLOWED"
    const val TOOL_NOT_ALLOWED = "WORKFLOW_TOOL_NOT_ALLOWED"
    const val INPUT_REQUIRED = "WORKFLOW_INPUT_REQUIRED"
    const val INPUT_UNKNOWN = "WORKFLOW_INPUT_UNKNOWN"
    const val INPUT_INVALID = "WORKFLOW_INPUT_INVALID"
    const val INPUT_TOO_LONG = "WORKFLOW_INPUT_TOO_LONG"
    const val GOAL_INVALID = "WORKFLOW_GOAL_INVALID"
    const val GOAL_TOO_LONG = "WORKFLOW_GOAL_TOO_LONG"
    const val MODEL_BINDING_INVALID = "WORKFLOW_MODEL_BINDING_INVALID"
    const val MODEL_REQUIRES_NETWORK = "WORKFLOW_MODEL_REQUIRES_NETWORK"
    const val MODEL_PROVIDER_NOT_ALLOWED = "WORKFLOW_MODEL_PROVIDER_NOT_ALLOWED"
    const val MODEL_UNAVAILABLE = "WORKFLOW_MODEL_UNAVAILABLE"
    const val TASK_CREATE_REJECTED = "WORKFLOW_TASK_CREATE_REJECTED"
    const val TASK_ANCHOR_MISSING = "WORKFLOW_TASK_ANCHOR_MISSING"
    const val RUN_START_REJECTED = "WORKFLOW_RUN_START_REJECTED"
    const val LAUNCH_FAILED = "WORKFLOW_LAUNCH_FAILED"
    const val ADMIN_UNAVAILABLE = "WORKFLOW_ADMIN_UNAVAILABLE"
}

/** Typed failure used by the parser, store, preflight, launcher and the app adapter. */
class AgentWorkflowException(
    val code: String,
    message: String,
    val safeMessage: String = AgentWorkflowSafeMessages.forCode(code),
    cause: Throwable? = null
) : Exception(message, cause) {
    init {
        require(code.isNotBlank()) { "workflow error code must not be blank" }
        require(safeMessage.isNotBlank()) { "workflow safe message must not be blank" }
    }
}

/** User-facing fallback text for every stable code. Unknown codes degrade to a generic message. */
object AgentWorkflowSafeMessages {
    fun forCode(code: String): String = when (code) {
        AgentWorkflowErrorCodes.RECIPE_INVALID -> "The task template format is invalid. Check the template contents."
        AgentWorkflowErrorCodes.UNSUPPORTED_SCHEMA -> "The task template version is not supported."
        AgentWorkflowErrorCodes.DUPLICATE_ID -> "A task template with the same name already exists."
        AgentWorkflowErrorCodes.VERSION_CONFLICT -> "job template version conflict. Please refresh and try again."
        AgentWorkflowErrorCodes.NOT_FOUND -> "The task template does not exist or has been removed."
        AgentWorkflowErrorCodes.ARCHIVED -> "The task template is archived and cannot be created."
        AgentWorkflowErrorCodes.REVOKED -> "The task template has been cancelled and cannot be created."
        AgentWorkflowErrorCodes.STORE_FAILURE -> "Task template storage is temporarily unavailable."
        AgentWorkflowErrorCodes.STORE_CORRUPT -> "Task template storage is corrupted and reading stopped."
        AgentWorkflowErrorCodes.LIMIT_EXCEEDED -> "The number or length of task templates exceeds the limit."
        AgentWorkflowErrorCodes.NETWORK_POLICY_UNSUPPORTED ->
            "The task template allows only local models and does not state the networking strategy."
        AgentWorkflowErrorCodes.WRITE_TOOL_NOT_ALLOWED ->
            "The task template can only be used as a read-only tool and cannot be declared as a writing tool."
        AgentWorkflowErrorCodes.TOOL_NOT_ALLOWED -> "The task template refers to unusable tools."
        AgentWorkflowErrorCodes.INPUT_REQUIRED -> "Please fill in the input required by the template."
        AgentWorkflowErrorCodes.INPUT_UNKNOWN -> "Submits the undeclared input of the template."
        AgentWorkflowErrorCodes.INPUT_INVALID -> "Enter the contents that contain an impermissible character."
        AgentWorkflowErrorCodes.INPUT_TOO_LONG -> "Enter content that exceeds the template limit."
        AgentWorkflowErrorCodes.GOAL_INVALID -> "Invalid task objective."
        AgentWorkflowErrorCodes.GOAL_TOO_LONG -> "Mission targets exceeded the length limit."
        AgentWorkflowErrorCodes.MODEL_BINDING_INVALID -> "The selected model does not support the Agent tool protocol."
        AgentWorkflowErrorCodes.MODEL_REQUIRES_NETWORK -> "Local models cannot use cloud-based models."
        AgentWorkflowErrorCodes.MODEL_PROVIDER_NOT_ALLOWED -> "The task template does not allow the selected model to be used."
        AgentWorkflowErrorCodes.MODEL_UNAVAILABLE -> "Template bound models are not currently available."
        AgentWorkflowErrorCodes.TASK_CREATE_REJECTED -> "Job creation was rejected."
        AgentWorkflowErrorCodes.TASK_ANCHOR_MISSING ->
            "If a task has been submitted but the task cannot be identified, please check the task list."
        AgentWorkflowErrorCodes.RUN_START_REJECTED -> "The task was created, but the start-up was refused."
        AgentWorkflowErrorCodes.LAUNCH_FAILED -> "Could not start the task template. Try again later."
        AgentWorkflowErrorCodes.ADMIN_UNAVAILABLE -> "The task template management has not yet been accessed."
        else -> "The task template operation failed. Please try again later."
    }
}

/**
 * Code-owned allowlist of tools a recipe may request.
 *
 * Only the frozen built-in V1 tools are addressable and only while their host side effect is
 * READ_ONLY. A recipe can narrow this list but can never add an MCP, package, shell, UI or write
 * operation.
 */
object AgentWorkflowToolAllowlist {
    val READ_ONLY_TOOL_KEYS: List<String> =
        AgentV1ToolSpecs.TOOL_KEYS
            .filter { key -> AgentV1ToolSpecs.sideEffect(key) == AgentToolSideEffect.READ_ONLY }
            .sorted()

    val KNOWN_TOOL_KEYS: Set<String> = AgentV1ToolSpecs.TOOL_KEYS.toSet()

    fun isReadOnlyTool(toolKey: String): Boolean = toolKey in READ_ONLY_TOOL_KEYS

    fun isKnownTool(toolKey: String): Boolean = toolKey in KNOWN_TOOL_KEYS
}

internal fun workflowFailure(
    code: String,
    detail: String,
    cause: Throwable? = null
): Nothing = throw AgentWorkflowException(code, detail, cause = cause)
