package ir.namoo.hadeeth.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import ir.namoo.commons.repository.DataResult

class HadeethOnlineRepository(private val httpClient: HttpClient) {
    private val baseApi = "https://hadeethenc.com/api/v1"

    suspend fun getLanguages(): DataResult<Any> {
        runCatching {
            val result = httpClient.get("$baseApi/languages")
            return when (result.status) {
                HttpStatusCode.OK -> DataResult.Success(result.body<List<Language>>())
                else -> DataResult.Error("Error get languages, message: ${result.body<String>()}")
            }
        }.onFailure {
            return DataResult.Error("Error get languages, message: ${it.message}")
        }.getOrElse { return DataResult.Error("Error get languages, message: ${it.message}") }
    }

    suspend fun getCategories(language: String): DataResult<Any> {
        runCatching {
            val result = httpClient.get("$baseApi/categories/list/?language=$language")
            return when (result.status) {
                HttpStatusCode.OK -> DataResult.Success(result.body<List<Category>>())
                else -> DataResult.Error("Error get categories, message: ${result.body<String>()}")
            }
        }.onFailure {
            return DataResult.Error("Error get categories, message: ${it.message}")
        }.getOrElse {
            return DataResult.Error("Error get categories, message: ${it.message}")
        }
    }

    suspend fun getHadeethList(
        language: String, categoryId: Int, page: Int, perPage: Int
    ): DataResult<Any> {
        runCatching {
            val result =
                httpClient.get("$baseApi/hadeeths/list/?language=$language&category_id=$categoryId&page=$page&per_page=$perPage")
            return when (result.status) {
                HttpStatusCode.OK -> DataResult.Success(result.body<HadeethList>())
                else -> DataResult.Error("Error get hadeeth list, message: ${result.body<String>()}")
            }
        }.onFailure {
            return DataResult.Error("Error get hadeeth list, message: ${it.message}")
        }.getOrElse {
            return DataResult.Error("Error get hadeeth list, message: ${it.message}")
        }
    }

    suspend fun getHadeeth(language: String, hadeethID: Int): DataResult<Any> {
        runCatching {
            val result = httpClient.get("$baseApi/hadeeths/one/?language=$language&id=$hadeethID")
            return when (result.status) {
                HttpStatusCode.OK -> DataResult.Success(result.body<Hadeeth>())
                else -> DataResult.Error("Error get hadeeth, message: ${result.body<String>()}")
            }
        }.onFailure {
            return DataResult.Error("Error get hadeeth, message: ${it.message}")
        }.getOrElse {
            return DataResult.Error("Error get hadeeth, message: ${it.message}")
        }
    }
}
