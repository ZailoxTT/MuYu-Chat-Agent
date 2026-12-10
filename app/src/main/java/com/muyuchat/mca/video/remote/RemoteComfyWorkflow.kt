package com.muyuchat.mca.video.remote

import com.muyuchat.core.video.contract.VideoErrorCode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Validated ComfyUI API-format workflow (`{ nodeId: { class_type, inputs } }`).
 *
 * The graph is re-serialized as the `prompt` member of POST /prompt. UI-format exports, non-object
 * nodes, oversized graphs and image-upload nodes are rejected BEFORE any network call. Upload nodes
 * are never removed or rewritten: V3-01 has no remote image upload, so silently deleting a
 * LoadImage node would execute a different graph than the user saved.
 */
internal class RemoteComfyWorkflow private constructor(
    val graph: JSONObject,
    val nodeClasses: Map<String, String>,
) {

    companion object {
        const val MAX_NODES = 128
        const val UPLOAD_UNSUPPORTED_MESSAGE = "V3-01 Not supporting remote graphics video upload; please use Vincent video"

        fun parse(raw: String): RemoteComfyWorkflow {
            if (raw.length > REMOTE_MAX_REQUEST_BODY_BYTES) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.INPUT_TOO_LARGE,
                    "Remote Workstream JSON exceeded the 4MiB limit",
                )
            }
            val graph = try {
                JSONObject(raw)
            } catch (_: Exception) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.WORKFLOW_INVALID,
                    "Original workflow must be a ComfyUI API-format JSON object",
                )
            }
            if (graph.opt("nodes") is JSONArray || graph.opt("links") is JSONArray) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.WORKFLOW_INVALID,
                    "ComfyUI UI format (nodes/links); please export API format before submitting",
                )
            }
            if (graph.length() == 0) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.WORKFLOW_INVALID,
                    "Original workflow has no no nodes",
                )
            }
            if (graph.length() > MAX_NODES) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.INPUT_TOO_LARGE,
                    "Original workflow nodes ${graph.length()} Overceeding the ceiling ${MAX_NODES}",
                )
            }
            val classes = LinkedHashMap<String, String>(graph.length())
            val keys = graph.keys()
            while (keys.hasNext()) {
                val nodeId = keys.next()
                val node = graph.optJSONObject(nodeId)
                    ?: throw RemoteComfyWorkflowException(
                        VideoErrorCode.WORKFLOW_INVALID,
                        "Node '${nodeId} 'is not an API-format object",
                    )
                val classType = node.opt("class_type") as? String
                if (classType == null || classType.isBlank()) {
                    throw RemoteComfyWorkflowException(
                        VideoErrorCode.WORKFLOW_INVALID,
                        "Missing string of node '${nodeId} 'class_type",
                    )
                }
                if (isUploadClass(classType)) {
                    throw RemoteComfyWorkflowException(
                        VideoErrorCode.INPUT_INVALID,
                        UPLOAD_UNSUPPORTED_MESSAGE,
                    )
                }
                classes[nodeId] = classType
            }
            return RemoteComfyWorkflow(graph, classes)
        }

        /**
         * `{"prompt": <saved graph>, "client_id": <uuid>}`. The body cap is enforced on the exact
         * UTF-8 bytes that would be sent, not on the character count.
         */
        fun promptBody(workflow: RemoteComfyWorkflow, clientId: String): ByteArray {
            val root = JSONObject()
                .put("prompt", workflow.graph)
                .put("client_id", clientId)
            val bytes = root.toString().toByteArray(Charsets.UTF_8)
            if (bytes.size > REMOTE_MAX_REQUEST_BODY_BYTES) {
                throw RemoteComfyWorkflowException(
                    VideoErrorCode.INPUT_TOO_LARGE,
                    "Remote submission exceeding the 4MiB limit",
                )
            }
            return bytes
        }

        /** Only a non-empty, bounded, control-free string is a usable prompt identity. */
        fun readPromptId(body: JSONObject?): String {
            val value = (body?.opt("prompt_id")) as? String
            if (value == null || value.isBlank() || value.length > 256 || value.any { it.isISOControl() }) {
                throw RemoteComfyProtocolException("Far from returning valid prompt_id")
            }
            // `addPathSegment("." / "..")` is normalized away by HttpUrl; reject those exact ids and
            // path separators so a server cannot turn a history lookup into another path.
            if (value == "." || value == ".." || value.contains('/') || value.contains('\\')) {
                throw RemoteComfyProtocolException("Far from returning valid prompt_id")
            }
            return value
        }

        private fun isUploadClass(classType: String): Boolean {
            val compact = classType.lowercase().filterNot { it == '_' || it == '-' || it.isWhitespace() }
            return compact.contains("loadimage") || compact.contains("upload")
        }
    }
}
