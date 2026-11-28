package com.agrilens.field.network

import com.agrilens.field.model.AssignmentListResponse
import com.agrilens.field.model.AssignmentResponse
import com.agrilens.field.colorimetry.ColorimetricConfig
import com.agrilens.field.model.BarangayListResponse
import com.agrilens.field.model.CompleteAssignmentRequest
import com.agrilens.field.model.CompleteAssignmentResponse
import com.agrilens.field.model.CreateAnalysisRequest
import com.agrilens.field.model.CreateAnalysisResponse
import com.agrilens.field.model.DashboardResponse
import com.agrilens.field.model.FarmBoundaryResponse
import com.agrilens.field.model.FarmListResponse
import com.agrilens.field.model.FarmerListResponse
import com.agrilens.field.model.LoginRequest
import com.agrilens.field.model.LoginResponse
import com.agrilens.field.model.MobileColorimetricSyncResponse
import com.agrilens.field.model.ResultLinkResponse
import com.agrilens.field.model.SaveBoundaryRequest
import com.agrilens.field.model.ScheduleAssignmentRequest
import com.agrilens.field.model.ScheduleAssignmentResponse
import com.agrilens.field.model.TaskListResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {

    @POST("login")
    suspend fun login(@Body body: LoginRequest): Response<LoginResponse>

    @POST("logout")
    suspend fun logout(): Response<Unit>

    @GET("assignments")
    suspend fun listAssignments(): Response<AssignmentListResponse>

    @GET("assignments/{id}")
    suspend fun getAssignment(@Path("id") id: Long): Response<AssignmentResponse>

    @POST("assignments/{id}/start")
    suspend fun startAssignment(@Path("id") id: Long): Response<AssignmentResponse>

    @POST("assignments/{id}/complete")
    suspend fun completeAssignment(
        @Path("id") id: Long,
        @Body body: CompleteAssignmentRequest,
    ): Response<CompleteAssignmentResponse>

    @GET("dashboard")
    suspend fun getDashboard(): Response<DashboardResponse>

    @GET("barangays")
    suspend fun listBarangays(): Response<BarangayListResponse>

    @GET("barangays/{id}/farmers")
    suspend fun listFarmers(@Path("id") barangayId: Long): Response<FarmerListResponse>

    @GET("farmers/{id}/farms")
    suspend fun listFarms(@Path("id") farmerId: Long): Response<FarmListResponse>

    @POST("farms/{id}/analyses")
    suspend fun createAnalysis(
        @Path("id") farmId: Long,
        @Body body: CreateAnalysisRequest,
    ): Response<CreateAnalysisResponse>

    @POST("farms/{id}/assignments")
    suspend fun scheduleAssignment(
        @Path("id") farmId: Long,
        @Body body: ScheduleAssignmentRequest,
    ): Response<ScheduleAssignmentResponse>

    /** Colour charts for offline mobile colorimetric tests. */
    @GET("colorimetric/config")
    suspend fun getColorimetricConfig(): Response<ColorimetricConfig>

    /** Upload a finished mobile colorimetric test: `payload` JSON + photos[<name>] files. */
    @Multipart
    @POST("farms/{id}/mobile-colorimetric")
    suspend fun syncMobileColorimetric(
        @Path("id") farmId: Long,
        @Part("payload") payload: RequestBody,
        @Part photos: List<MultipartBody.Part>,
    ): Response<MobileColorimetricSyncResponse>

    @POST("samples/{id}/result-link")
    suspend fun getResultLink(@Path("id") sampleId: Long): Response<ResultLinkResponse>

    /** Farm boundary (corners + sizes) for mapping in the app. */
    @GET("farms/{id}/boundary")
    suspend fun getBoundary(@Path("id") farmId: Long): Response<FarmBoundaryResponse>

    /** 409 = changed on the website since base_updated_at (resend with force = true to replace). */
    @PUT("farms/{id}/boundary")
    suspend fun saveBoundary(
        @Path("id") farmId: Long,
        @Body body: SaveBoundaryRequest,
    ): Response<FarmBoundaryResponse>

    @GET("tasks")
    suspend fun listTasks(@Query("status") status: String): Response<TaskListResponse>
}
