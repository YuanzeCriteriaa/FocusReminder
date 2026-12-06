package com.example.focusreminder.todo.canvas

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Canvas LMS REST API 客户端（v2.9.8 课程作业导入）。
 * 鉴权：用户在 Canvas「个人设置 → New Access Token」生成的 Bearer Token。
 * 流程：拉在修课程列表 → 逐课程拉作业（Link header 分页）→ 展平为 [CanvasImportLogic.CanvasAssignment]。
 * 手动导入之外，v2.9.15 起也被自动导入 Worker（CanvasAutoImportWorker）昼间每小时调用。
 */
class CanvasApiClient {

    /** 导入失败的可读异常：message 直接给设置卡展示。 */
    class CanvasApiException(message: String) : Exception(message)

    private data class CourseDto(val id: Long = 0L, val name: String? = null)

    private data class AssignmentDto(
        val id: Long = 0L,
        val name: String? = null,
        @SerializedName("due_at") val dueAt: String? = null,
        val published: Boolean? = null,
        @SerializedName("html_url") val htmlUrl: String? = null
    )

    /** 拉取全部在修课程的全部未截止已发布作业。 */
    fun fetchAssignments(baseUrl: String, token: String): List<CanvasImportLogic.CanvasAssignment> {
        val client = httpClient()
        val courses = mutableListOf<CourseDto>()
        getPaginated(client, coursesUrl(baseUrl), token, "获取课程列表").forEach { raw ->
            runCatching { gson.fromJson(raw, Array<CourseDto>::class.java) }
                .getOrNull()?.let { courses.addAll(it.filter { c -> c.id != 0L }) }
        }
        val courseNames = courses.associate { it.id to (it.name ?: "") }

        val result = mutableListOf<CanvasImportLogic.CanvasAssignment>()
        courses.forEach { course ->
            val url = assignmentsUrl(baseUrl, course.id)
            // 单个课程被 restricted（403/404）时跳过，不影响整体导入
            getPaginated(client, url, token, "获取课程「${course.name ?: course.id}」作业", skipForbidden = true)
                .forEach { raw ->
                    runCatching { gson.fromJson(raw, Array<AssignmentDto>::class.java) }
                        .getOrNull()?.forEach { dto ->
                            if (dto.id == 0L) return@forEach
                            result.add(
                                CanvasImportLogic.CanvasAssignment(
                                    assignmentId = dto.id,
                                    courseId = course.id,
                                    courseName = courseNames[course.id] ?: "",
                                    title = dto.name ?: "",
                                    dueAtMillis = parseDueAt(dto.dueAt),
                                    published = dto.published == true
                                )
                            )
                        }
                }
        }
        return result
    }

    // ---- 内部实现 ----

    private fun httpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun coursesUrl(baseUrl: String): String =
        "$baseUrl/api/v1/courses?enrollment_state=active&per_page=100"

    private fun assignmentsUrl(baseUrl: String, courseId: Long): String =
        "$baseUrl/api/v1/courses/$courseId/assignments?per_page=100&order_by=due_at"

    /** 逐页 GET，按 Link header rel="next" 翻页；返回每页原始 JSON 文本。 */
    private fun getPaginated(
        client: OkHttpClient,
        firstUrl: String,
        token: String,
        what: String,
        skipForbidden: Boolean = false
    ): List<String> {
        val pages = mutableListOf<String>()
        var url: String? = firstUrl
        while (url != null) {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val response: Response = try {
                client.newCall(request).execute()
            } catch (e: IOException) {
                throw CanvasApiException("网络请求失败（$what）：${e.message ?: "无法连接"}")
            }
            response.use { resp ->
                when {
                    resp.isSuccessful -> {
                        pages.add(resp.body?.string().orEmpty())
                        url = nextPageUrl(resp.header("Link"))
                    }
                    (resp.code == 401) ->
                        throw CanvasApiException("API 密钥无效或已过期（401），请到 Canvas 网页端重新生成")
                    (resp.code == 403 || resp.code == 404) && skipForbidden -> url = null
                    else -> throw CanvasApiException("请求失败（$what）：HTTP ${resp.code}")
                }
            }
        }
        return pages
    }

    /** 解析 Link header 中的 rel="next" 地址，如 `<https://…page=2>; rel="next"`。 */
    private fun nextPageUrl(link: String?): String? {
        if (link.isNullOrBlank()) return null
        return link.split(",")
            .map { it.trim() }
            .firstOrNull { it.endsWith("rel=\"next\"") || it.endsWith("rel='next'") }
            ?.let { segment ->
                Regex("<(.*?)>").find(segment)?.groupValues?.getOrNull(1)
            }
            ?.takeIf { it.isNotBlank() }
    }

    /** Canvas due_at 为 ISO8601（如 2026-11-20T13:00:00Z），解析失败返回 null（视为无截止）。 */
    private fun parseDueAt(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
    }

    private val gson = Gson()
}
