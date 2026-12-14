package com.resumescreening.storage;

import java.io.IOException;

/** Private object storage boundary; references stored in the database are local keys or legacy paths. */
public interface ObjectStorageService {
    String store(String bucket, String key, byte[] content, String contentType) throws IOException;
    byte[] read(String bucket, String reference) throws IOException;
    boolean exists(String bucket, String reference);
    void delete(String bucket, String reference) throws IOException;
}
