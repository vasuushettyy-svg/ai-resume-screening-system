package com.resumescreening.storage;

public final class StorageBuckets {
    public static final String RESUMES = "resumes";
    public static final String CANDIDATE_PHOTOS = "candidate-photos";

    private StorageBuckets() {}

    public static boolean isAllowed(String bucket) {
        return RESUMES.equals(bucket) || CANDIDATE_PHOTOS.equals(bucket);
    }
}
