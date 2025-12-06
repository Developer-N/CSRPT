package ir.namoo.commons.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ServerAthanModel(
    val id: Int,
    val name: String,
    @SerialName("file_link")
    val fileLink: String,
    @SerialName("github_link")
    val githubLink: String,
    @SerialName("file_title")
    val fileTitle: String
)

@Serializable
data class ServerAthanModelResponse(
    val status: Int,
    val data: List<ServerAthanModel>,
    val msg: String
)
