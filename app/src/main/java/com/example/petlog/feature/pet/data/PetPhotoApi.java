package com.example.petlog.feature.pet.data;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.HTTP;
import retrofit2.http.POST;
import retrofit2.http.Path;

interface PetPhotoApi {
    String BUCKET = "pet-profile-photos";

    @POST("storage/v1/object/" + BUCKET + "/{path}")
    Call<ResponseBody> upload(@Path(value = "path", encoded = true) String path, @Body RequestBody jpeg);

    @POST("storage/v1/object/sign/" + BUCKET + "/{path}")
    Call<SignedPhoto> sign(@Path(value = "path", encoded = true) String path, @Body JsonObject expiration);

    @HTTP(method = "DELETE", path = "storage/v1/object/" + BUCKET, hasBody = true)
    Call<ResponseBody> delete(@Body JsonObject paths);

    final class SignedPhoto {
        @SerializedName("signedURL")
        String url;
    }
}
