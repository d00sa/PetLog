package com.example.petlog.feature.pet.data;

import com.google.gson.annotations.SerializedName;

import java.math.BigDecimal;
import java.util.List;

import okhttp3.RequestBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.POST;
import retrofit2.http.PATCH;
import retrofit2.http.Query;

public interface PetApi {
    @POST("rest/v1/rpc/delete_pet")
    Call<DeletionReceipt> deletePet(@Body DeletePet request);

    final class DeletePet {
        @SerializedName("p_pet_id") final String petId;

        DeletePet(String petId) {
            this.petId = petId;
        }
    }

    final class DeletionReceipt {
        @SerializedName("schedule_ids") List<String> scheduleIds;
        @SerializedName("profile_image_path") String photoPath;
    }

    String PROFILE_COLUMNS = "id,name,species,breed,birth_date,breed_size,weight_kg,adoption_date,profile_image_path,"
            + "stride_length_cm";

    @GET("rest/v1/pets?select=" + PROFILE_COLUMNS + "&order=created_at.asc,id.asc")
    Call<List<PetProfile>> findMine(@Query("owner_id") String ownerFilter);

    @GET("rest/v1/pets?select=" + PROFILE_COLUMNS)
    Call<List<PetProfile>> findOne(@Query("id") String petFilter, @Query("owner_id") String ownerFilter);

    // 응답을 받지 못해 재시도해도 같은 등록 ID로 행이 중복 생성되지 않습니다.
    @Headers("Prefer: resolution=ignore-duplicates,return=representation")
    @POST("rest/v1/pets?on_conflict=id&select=" + PROFILE_COLUMNS)
    Call<List<PetProfile>> insert(@Body NewPet pet);

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/pets?select=" + PROFILE_COLUMNS)
    Call<List<PetProfile>> update(@Query("id") String petFilter, @Query("owner_id") String ownerFilter,
                                     @Body RequestBody fields);

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/pets?select=" + PROFILE_COLUMNS)
    Call<List<PetProfile>> updatePhoto(@Query("id") String petFilter, @Query("owner_id") String ownerFilter,
                                       @Query("profile_image_path") String originalPath, @Body RequestBody fields);

    final class NewPet extends ProfileFields {
        final String id;
        @SerializedName("owner_id")
        final String ownerId;
        @SerializedName("profile_image_path")
        final String profileImagePath;

        NewPet(String ownerId, PetProfile profile) {
            super(profile);
            this.ownerId = ownerId;
            id = profile.id;
            profileImagePath = profile.profileImagePath;
        }
    }

    // 수정 요청에는 변경할 수 있는 프로필 필드만 담습니다.
    class ProfileFields {
        final String name;
        final String species;
        final String breed;
        @SerializedName("birth_date")
        final String birthDate;
        @SerializedName("breed_size")
        final String breedSize;
        @SerializedName("weight_kg")
        final BigDecimal weightKg;
        @SerializedName("stride_length_cm")
        final Integer strideLengthCm;
        @SerializedName("adoption_date")
        final String adoptionDate;

        ProfileFields(PetProfile profile) {
            name = profile.name;
            species = profile.species;
            breed = profile.breed;
            birthDate = profile.birthDate;
            breedSize = profile.breedSize;
            weightKg = profile.weightKg;
            strideLengthCm = profile.strideLengthCm;
            adoptionDate = profile.adoptionDate;
        }
    }
}
