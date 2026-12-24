package com.ako.dbuff.service.ocr;

import com.google.cloud.vision.v1.AnnotateImageRequest;
import com.google.cloud.vision.v1.AnnotateImageResponse;
import com.google.cloud.vision.v1.BatchAnnotateImagesResponse;
import com.google.cloud.vision.v1.EntityAnnotation;
import com.google.cloud.vision.v1.Feature;
import com.google.cloud.vision.v1.Image;
import com.google.cloud.vision.v1.ImageAnnotatorClient;
import com.google.cloud.vision.v1.Page;
import com.google.protobuf.ByteString;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Text detection with Google Cloud Vision.
 *
 * <p>The Vision API rejects requests whose (base64-encoded) payload is too large, so images at or
 * above {@link #MAX_IMAGE_SIZE_BYTES} are transparently re-encoded/scaled down before being sent.
 */
@Slf4j
@Component
public class GoogleTextDetector implements TextDetector {

  /** Google Vision has a request size limit; keep the raw image comfortably under it. */
  static final int MAX_IMAGE_SIZE_BYTES = 4 * 1024 * 1024;

  /** Lowest JPEG quality we will drop to while trying to fit under the size limit. */
  private static final float MIN_JPEG_QUALITY = 0.3f;

  private final ImageAnnotatorClient imageAnnotatorClient;

  /**
   * @param imageAnnotatorClient the Vision client, empty when no usable Google credentials were
   *     found — see {@code VisionConfig#imageAnnotatorClient()}. Taking this as an {@link Optional}
   *     keeps a missing credential from failing the application context, so only OCR degrades.
   */
  public GoogleTextDetector(Optional<ImageAnnotatorClient> imageAnnotatorClient) {
    this.imageAnnotatorClient = imageAnnotatorClient.orElse(null);
  }

  @Override
  public DetectedText detect(byte[] imageBytes) {
    if (imageAnnotatorClient == null) {
      throw new IllegalStateException(
          "OCR is unavailable: no Google Vision client was created. Set "
              + "google.vision.credentials-path (or GOOGLE_APPLICATION_CREDENTIALS) and restart.");
    }
    if (imageBytes == null || imageBytes.length == 0) {
      throw new IllegalArgumentException("Image is empty");
    }

    byte[] payload = compressIfNeeded(imageBytes);

    Image image = Image.newBuilder().setContent(ByteString.copyFrom(payload)).build();
    Feature feature = Feature.newBuilder().setType(Feature.Type.DOCUMENT_TEXT_DETECTION).build();
    AnnotateImageRequest request =
        AnnotateImageRequest.newBuilder().addFeatures(feature).setImage(image).build();

    BatchAnnotateImagesResponse batchResponse =
        imageAnnotatorClient.batchAnnotateImages(List.of(request));
    AnnotateImageResponse response = batchResponse.getResponses(0);

    if (response.hasError()) {
      throw new IllegalStateException(
          "Google Vision returned an error: " + response.getError().getMessage());
    }
    return toDetectedText(response);
  }

  private static DetectedText toDetectedText(AnnotateImageResponse response) {
    List<EntityAnnotation> annotations = response.getTextAnnotationsList();
    List<DetectedText.Word> words = new ArrayList<>();
    // Index 0 is the whole-image text block; indexes 1..N are individual words with boxes.
    for (int i = 1; i < annotations.size(); i++) {
      EntityAnnotation annotation = annotations.get(i);
      List<DetectedText.Point> corners =
          annotation.getBoundingPoly().getVerticesList().stream()
              .map(vertex -> new DetectedText.Point(vertex.getX(), vertex.getY()))
              .toList();
      if (!corners.isEmpty()) {
        words.add(
            new DetectedText.Word(annotation.getDescription(), new DetectedText.Box(corners)));
      }
    }
    Page page =
        response.getFullTextAnnotation().getPagesCount() > 0
            ? response.getFullTextAnnotation().getPages(0)
            : Page.getDefaultInstance();
    return new DetectedText(page.getWidth(), page.getHeight(), List.copyOf(words));
  }

  /**
   * Returns the image unchanged when it is already under {@link #MAX_IMAGE_SIZE_BYTES}, otherwise
   * re-encodes it as JPEG, progressively lowering quality and then scaling dimensions until it
   * fits.
   *
   * @param imageBytes the raw image bytes
   * @return image bytes guaranteed (best effort) to be under the size limit
   */
  byte[] compressIfNeeded(byte[] imageBytes) {
    if (imageBytes.length < MAX_IMAGE_SIZE_BYTES) {
      return imageBytes;
    }

    log.warn(
        "Image size {} bytes >= limit {} bytes; compressing before sending to Google Vision",
        imageBytes.length,
        MAX_IMAGE_SIZE_BYTES);

    try {
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
      if (image == null) {
        log.warn("Unable to decode image for compression; sending original bytes");
        return imageBytes;
      }

      // First pass: keep dimensions, drop JPEG quality.
      for (float quality = 0.85f; quality >= MIN_JPEG_QUALITY; quality -= 0.15f) {
        byte[] encoded = encodeJpeg(image, quality);
        if (encoded.length < MAX_IMAGE_SIZE_BYTES) {
          log.warn("Compressed image to {} bytes at JPEG quality {}", encoded.length, quality);
          return encoded;
        }
      }

      // Second pass: still too big, scale dimensions down by 25% at a time.
      BufferedImage scaled = image;
      for (int attempt = 0; attempt < 6; attempt++) {
        int newWidth = (int) (scaled.getWidth() * 0.75);
        int newHeight = (int) (scaled.getHeight() * 0.75);
        if (newWidth <= 0 || newHeight <= 0) {
          break;
        }
        scaled = scale(scaled, newWidth, newHeight);
        byte[] encoded = encodeJpeg(scaled, MIN_JPEG_QUALITY);
        if (encoded.length < MAX_IMAGE_SIZE_BYTES) {
          log.warn(
              "Compressed image to {} bytes at {}x{} (JPEG quality {})",
              encoded.length,
              newWidth,
              newHeight,
              MIN_JPEG_QUALITY);
          return encoded;
        }
      }

      log.warn("Could not compress image below limit; sending best-effort smallest encoding");
      return encodeJpeg(scaled, MIN_JPEG_QUALITY);
    } catch (IOException e) {
      log.warn("Failed to compress image; sending original bytes", e);
      return imageBytes;
    }
  }

  private byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
    // JPEG has no alpha channel; flatten onto an RGB canvas to avoid encoding failures.
    BufferedImage rgb =
        new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = rgb.createGraphics();
    graphics.drawImage(image, 0, 0, null);
    graphics.dispose();

    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    ImageWriteParam param = writer.getDefaultWriteParam();
    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
    param.setCompressionQuality(quality);

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
      writer.setOutput(ios);
      writer.write(null, new IIOImage(rgb, null, null), param);
    } finally {
      writer.dispose();
    }
    return out.toByteArray();
  }

  private BufferedImage scale(BufferedImage source, int width, int height) {
    BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = scaled.createGraphics();
    graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    graphics.drawImage(source, 0, 0, width, height, null);
    graphics.dispose();
    return scaled;
  }
}
