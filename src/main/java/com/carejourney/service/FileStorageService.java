package com.carejourney.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stores uploaded medical reports outside public static resources using
 * UUID filenames and strict extension, MIME type, size, and magic-byte validation.
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    public static final long MAX_REPORT_BYTES = 10L * 1024L * 1024L;
    private static final Set<String> REPORT_EXTENSIONS = Set.of(".pdf", ".jpg", ".jpeg", ".png");
    private static final Set<String> REPORT_MIME_TYPES = Set.of("application/pdf", "image/jpeg", "image/png");

    private static final Map<String, String> MEDIA_EXTENSIONS = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    private final Path medicalReportsDir;
    private final Path hospitalMediaDir;

    public FileStorageService(@Value("${carejourney.upload-dir:./uploads}") String uploadDir) {
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.medicalReportsDir = root.resolve("medical-reports").normalize();
        this.hospitalMediaDir = root.resolve("hospital-media").normalize();
    }

    public String storeMedicalReport(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > MAX_REPORT_BYTES) {
            throw new IllegalArgumentException("Medical report exceeds the 10 MB limit.");
        }

        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = extractExtension(originalName);
        if (!REPORT_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("Only PDF, JPG, and PNG files are allowed.");
        }

        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!REPORT_MIME_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("Invalid file MIME type. Allowed: PDF, JPG, PNG.");
        }

        validateMagicBytes(file, ext);

        try {
            Files.createDirectories(medicalReportsDir);
            String storedFilename = UUID.randomUUID() + ext;
            Path target = medicalReportsDir.resolve(storedFilename).normalize();
            if (!target.startsWith(medicalReportsDir)) {
                throw new IllegalArgumentException("Invalid storage path.");
            }
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return storedFilename;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not store uploaded medical report.", ex);
        }
    }

    public Resource loadMedicalReportAsResource(String storedFilename) {
        if (storedFilename == null || storedFilename.isBlank()) {
            throw new IllegalArgumentException("Missing report filename.");
        }
        Path filePath = medicalReportsDir.resolve(storedFilename).normalize();
        if (!filePath.startsWith(medicalReportsDir) || !Files.exists(filePath)) {
            throw new IllegalArgumentException("Medical report not found.");
        }
        try {
            return new UrlResource(filePath.toUri());
        } catch (MalformedURLException ex) {
            throw new IllegalStateException("Invalid medical report path.", ex);
        }
    }

    /**
     * Deletes an uploaded medical report file from disk. Logs and returns false on IO errors
     * so callers can inform the admin without rolling back database deletion.
     */
    public boolean deleteMedicalReport(String storedFilename) {
        if (storedFilename == null || storedFilename.isBlank()) {
            return true;
        }
        try {
            Path filePath = medicalReportsDir.resolve(storedFilename).normalize();
            if (!filePath.startsWith(medicalReportsDir)) {
                log.warn("Refused to delete medical report outside target folder: {}", storedFilename);
                return false;
            }
            return Files.deleteIfExists(filePath) || !Files.exists(filePath);
        } catch (IOException ex) {
            log.error("Failed to delete medical report file '{}': {}", storedFilename, ex.getMessage(), ex);
            return false;
        }
    }

    public String storeHospitalMedia(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > 5L * 1024L * 1024L) {
            throw new IllegalArgumentException("Image exceeds 5 MB limit.");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        String ext = MEDIA_EXTENSIONS.get(contentType);
        if (ext == null) {
            throw new IllegalArgumentException("Only JPG, PNG, and WebP images are allowed.");
        }
        validateMediaMagicBytes(file, ext);
        try {
            Files.createDirectories(hospitalMediaDir);
            String filename = UUID.randomUUID() + ext;
            Path target = hospitalMediaDir.resolve(filename).normalize();
            if (!target.startsWith(hospitalMediaDir)) {
                throw new IllegalArgumentException("Invalid storage path.");
            }
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return "/uploads/hospital-media/" + filename;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not store hospital image.", ex);
        }
    }

    private void validateMediaMagicBytes(MultipartFile file, String ext) {
        byte[] header = new byte[12];
        try (InputStream in = file.getInputStream()) {
            int read = in.read(header);
            if (read < 4) {
                throw new IllegalArgumentException("Uploaded image appears empty or corrupted.");
            }
            if (".png".equals(ext)) {
                boolean isPng = (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
                if (!isPng) {
                    throw new IllegalArgumentException("Image contents do not match PNG format.");
                }
            } else if (".webp".equals(ext)) {
                boolean isWebp = read >= 12
                        && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                        && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
                if (!isWebp) {
                    throw new IllegalArgumentException("Image contents do not match WebP format.");
                }
            } else {
                boolean isJpeg = (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
                if (!isJpeg) {
                    throw new IllegalArgumentException("Image contents do not match JPEG format.");
                }
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not inspect uploaded image.");
        }
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) {
            return "";
        }
        return filename.substring(dot).toLowerCase(Locale.ROOT);
    }

    private void validateMagicBytes(MultipartFile file, String ext) {
        byte[] header = new byte[8];
        try (InputStream in = file.getInputStream()) {
            int read = in.read(header);
            if (read < 4) {
                throw new IllegalArgumentException("Uploaded file appears empty or corrupted.");
            }
            if (".pdf".equals(ext)) {
                boolean isPdf = header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F';
                if (!isPdf) {
                    throw new IllegalArgumentException("File contents do not match PDF format.");
                }
            } else if (".png".equals(ext)) {
                boolean isPng = (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
                if (!isPng) {
                    throw new IllegalArgumentException("File contents do not match PNG format.");
                }
            } else {
                boolean isJpeg = (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
                if (!isJpeg) {
                    throw new IllegalArgumentException("File contents do not match JPEG format.");
                }
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not inspect uploaded file.");
        }
    }
}
