package com.qingyu.app.data.remote

import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface QingyuApi {
    @POST("api/v1/auth/register")
    suspend fun register(@Body body: RegisterRequest): TokenResponse

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): TokenResponse

    @GET("api/v1/auth/me")
    suspend fun me(@Header("Authorization") auth: String): UserMeDto

    @GET("api/v1/profile")
    suspend fun getProfile(@Header("Authorization") auth: String): ProfileDto

    @PUT("api/v1/profile")
    suspend fun putProfile(
        @Header("Authorization") auth: String,
        @Body body: ProfileDto
    ): ProfileDto

    @Multipart
    @POST("api/v1/profile/avatar")
    suspend fun uploadAvatar(
        @Header("Authorization") auth: String,
        @Part file: MultipartBody.Part
    ): ProfileDto

    @POST("api/v1/onboarding/chat")
    suspend fun onboardingChat(
        @Header("Authorization") auth: String,
        @Body body: OnboardingChatRequest
    ): OnboardingChatResponse

    @GET("api/v1/matches/daily")
    suspend fun dailyMatches(
        @Header("Authorization") auth: String,
        @Query("refresh") refresh: Boolean = false
    ): DailyMatchesResponse

    @POST("api/v1/matches/{target_user_id}/action")
    suspend fun matchAction(
        @Header("Authorization") auth: String,
        @Path("target_user_id") targetUserId: String,
        @Body body: MatchActionRequest
    ): MatchActionResponse

    @GET("api/v1/conversations")
    suspend fun conversations(@Header("Authorization") auth: String): List<ConversationDto>

    @GET("api/v1/conversations/{conversation_id}/messages")
    suspend fun messages(
        @Header("Authorization") auth: String,
        @Path("conversation_id") conversationId: String
    ): MessagesResponse

    @POST("api/v1/conversations/{conversation_id}/messages")
    suspend fun sendMessage(
        @Header("Authorization") auth: String,
        @Path("conversation_id") conversationId: String,
        @Body body: SendMessageRequest
    ): MessageDto

    @POST("api/v1/conversations/{conversation_id}/read")
    suspend fun markRead(
        @Header("Authorization") auth: String,
        @Path("conversation_id") conversationId: String,
        @Body body: MarkReadRequest = MarkReadRequest()
    ): MarkReadResponse

    @POST("api/v1/safety/block")
    suspend fun block(
        @Header("Authorization") auth: String,
        @Body body: SafetyRequest
    ): Map<String, Any>

    @POST("api/v1/safety/report")
    suspend fun report(
        @Header("Authorization") auth: String,
        @Body body: SafetyRequest
    ): Map<String, Any>
}
