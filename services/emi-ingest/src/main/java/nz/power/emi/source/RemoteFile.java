package nz.power.emi.source;

import java.time.Instant;

/**
 * What the server says about a file without downloading it. EMI redirects each file to
 * Azure Blob Storage, which returns an ETag that changes whenever the file is republished.
 */
public record RemoteFile(String etag, long sizeBytes, Instant lastModified) {
}
