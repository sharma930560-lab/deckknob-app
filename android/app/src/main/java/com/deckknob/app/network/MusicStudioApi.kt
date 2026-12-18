package com.deckknob.app.network

import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.data.model.MusicStudioJobListResponse
import com.deckknob.app.data.model.MusicStudioSeparateRequest
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

interface MusicStudioApi {

    @GET("api/music-studio/jobs/")
    suspend fun listJobs(): Response<MusicStudioJobListResponse>

    @Multipart
    @POST("api/music-studio/jobs/")
    suspend fun uploadAudio(
        @Part audio: MultipartBody.Part,
        @Part("action_mode") actionMode: RequestBody
    ): Response<MusicStudioJobDto>

    @GET("api/music-studio/jobs/{jobId}/")
    suspend fun getJob(@Path("jobId") jobId: String): Response<MusicStudioJobDto>

    @POST("api/music-studio/jobs/{jobId}/separate/")
    suspend fun startSeparation(
        @Path("jobId") jobId: String,
        @Body request: MusicStudioSeparateRequest
    ): Response<MusicStudioJobDto>

    @POST("api/music-studio/jobs/{jobId}/cancel/")
    suspend fun cancelJob(@Path("jobId") jobId: String): Response<MusicStudioJobDto>

    @POST("api/music-studio/jobs/{jobId}/retry/")
    suspend fun retryJob(@Path("jobId") jobId: String): Response<MusicStudioJobDto>

    @DELETE("api/music-studio/jobs/{jobId}/")
    suspend fun deleteJob(@Path("jobId") jobId: String): Response<Map<String, Boolean>>
}
