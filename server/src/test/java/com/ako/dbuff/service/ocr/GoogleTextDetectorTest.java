package com.ako.dbuff.service.ocr;

import com.ako.dbuff.config.VisionConfig;
import com.google.api.gax.retrying.RetrySettings;
import com.google.cloud.vision.v1.AnnotateImageResponse;
import com.google.cloud.vision.v1.BatchAnnotateImagesResponse;
import com.google.cloud.vision.v1.BoundingPoly;
import com.google.cloud.vision.v1.EntityAnnotation;
import com.google.cloud.vision.v1.ImageAnnotatorClient;
import com.google.cloud.vision.v1.Page;
import com.google.cloud.vision.v1.TextAnnotation;
import com.google.cloud.vision.v1.Vertex;
import com.google.rpc.Status;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleTextDetectorTest {

  @Mock private ImageAnnotatorClient imageAnnotatorClient;

  private GoogleTextDetector detector;

  @BeforeEach
  void setUp() {
    detector = new GoogleTextDetector(Optional.of(imageAnnotatorClient));
  }

  @Test
  void detect_mapsWordsBoxesAndPageSize_skippingTheWholeImageBlock() {
    BoundingPoly tilted =
        BoundingPoly.newBuilder()
            .addVertices(Vertex.newBuilder().setX(10).setY(20))
            .addVertices(Vertex.newBuilder().setX(50).setY(22))
            .addVertices(Vertex.newBuilder().setX(49).setY(32))
            .addVertices(Vertex.newBuilder().setX(9).setY(30))
            .build();
    answer(
        AnnotateImageResponse.newBuilder()
            .addTextAnnotations(EntityAnnotation.newBuilder().setDescription("whole text"))
            .addTextAnnotations(
                EntityAnnotation.newBuilder().setDescription("Termit").setBoundingPoly(tilted))
            .addTextAnnotations(EntityAnnotation.newBuilder().setDescription("boxless"))
            .setFullTextAnnotation(
                TextAnnotation.newBuilder()
                    .addPages(Page.newBuilder().setWidth(1920).setHeight(1080)))
            .build());

    DetectedText text = detector.detect(new byte[] {1, 2, 3});

    assertEquals(1920, text.width());
    assertEquals(1080, text.height());
    assertEquals(1, text.words().size());
    DetectedText.Word word = text.words().get(0);
    assertEquals("Termit", word.text());
    assertEquals(29, word.box().centerX());
    assertEquals(26, word.box().centerY());
    assertEquals(50, word.box().right());
    assertEquals(new DetectedText.Point(10, 20), word.box().corners().get(0));
  }

  @Test
  void detect_errorAnswer_throwsWithTheVisionMessage() {
    answer(
        AnnotateImageResponse.newBuilder()
            .setError(Status.newBuilder().setMessage("Bad image data."))
            .build());

    IllegalStateException thrown =
        assertThrows(IllegalStateException.class, () -> detector.detect(new byte[] {1}));

    assertEquals("Google Vision returned an error: Bad image data.", thrown.getMessage());
  }

  @Test
  void detect_noVisionClient_namesThePropertyToSet() {
    GoogleTextDetector withoutClient = new GoogleTextDetector(Optional.empty());

    IllegalStateException thrown =
        assertThrows(IllegalStateException.class, () -> withoutClient.detect(new byte[] {1}));

    assertTrue(thrown.getMessage().contains("google.vision.credentials-path"));
  }

  @Test
  void clientSettings_limitTheWholeCallAndEachAttemptTo15Seconds() {
    RetrySettings retry =
        VisionConfig.timeLimitedSettings().batchAnnotateImagesSettings().getRetrySettings();

    assertEquals(Duration.ofSeconds(15), retry.getTotalTimeoutDuration());
    assertEquals(Duration.ofSeconds(15), retry.getInitialRpcTimeoutDuration());
    assertEquals(Duration.ofSeconds(15), retry.getMaxRpcTimeoutDuration());
  }

  @Test
  void compressIfNeeded_smallImage_returnedUnchanged() {
    byte[] small = new byte[] {1, 2, 3, 4, 5};

    byte[] result = detector.compressIfNeeded(small);

    assertSame(small, result, "Images under the size limit must be returned unchanged");
  }

  @Test
  void compressIfNeeded_largeImage_compressedBelowLimit() throws IOException {
    byte[] large = buildLargePng();
    assertTrue(
        large.length >= GoogleTextDetector.MAX_IMAGE_SIZE_BYTES,
        "Test fixture must exceed the size limit; was " + large.length + " bytes");

    byte[] result = detector.compressIfNeeded(large);

    assertTrue(
        result.length < GoogleTextDetector.MAX_IMAGE_SIZE_BYTES,
        "Compressed image must be under the limit; was " + result.length + " bytes");
    assertTrue(result.length < large.length, "Compressed image must be smaller than the original");
  }

  private void answer(AnnotateImageResponse response) {
    when(imageAnnotatorClient.batchAnnotateImages(anyList()))
        .thenReturn(BatchAnnotateImagesResponse.newBuilder().addResponses(response).build());
  }

  /** Builds a PNG large enough to exceed the size limit (random noise resists compression). */
  private byte[] buildLargePng() throws IOException {
    int size = 3000;
    BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
    Random random = new Random(42);
    for (int x = 0; x < size; x++) {
      for (int y = 0; y < size; y++) {
        image.setRGB(x, y, new Color(random.nextInt()).getRGB());
      }
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }
}
