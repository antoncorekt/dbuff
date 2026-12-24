package com.ako.dbuff.service.ocr;

/** Reads the words of an image and where they are. */
public interface TextDetector {

  /**
   * @param imageBytes the raw image bytes (PNG, JPEG, etc.)
   * @throws IllegalStateException if text detection is unavailable or reports an error
   */
  DetectedText detect(byte[] imageBytes);
}
