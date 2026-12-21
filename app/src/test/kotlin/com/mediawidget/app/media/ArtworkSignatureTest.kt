package com.mediawidget.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ArtworkSignatureTest {
  @Test
  fun artworkSignature_isStableForIdenticalContent() {
    val first = artworkSignature(544, 544) { x, y -> 0xFF112233.toInt() xor (x * 31 + y) }
    val second = artworkSignature(544, 544) { x, y -> 0xFF112233.toInt() xor (x * 31 + y) }
    assertEquals(first, second)
  }

  @Test
  fun artworkSignature_changesWithDimensionsEvenForSamePixelPattern() {
    val square = artworkSignature(300, 300) { x, y -> x xor y }
    val wide = artworkSignature(400, 300) { x, y -> x xor y }
    assertNotEquals(square, wide)
  }

  @Test
  fun artworkSignature_detectsChangesAtSampledCornersAndCenter() {
    val base = artworkSignature(544, 544) { x, y -> (x * 3 + y * 7) }
    val cornerChanged = artworkSignature(544, 544) { x, y ->
      if (x == 0 && y == 0) 0xFFFFFF else (x * 3 + y * 7)
    }
    val bottomRightChanged = artworkSignature(544, 544) { x, y ->
      if (x == 543 && y == 543) 0x123456 else (x * 3 + y * 7)
    }
    val centerChanged = artworkSignature(544, 544) { x, y ->
      if (x == 289 && y == 289) 0xABCDEF else (x * 3 + y * 7)
    }
    assertNotEquals(base, cornerChanged)
    assertNotEquals(base, bottomRightChanged)
    assertNotEquals(base, centerChanged)
  }

  @Test
  fun artworkSignature_handlesOnePixelArtwork() {
    val black = artworkSignature(1, 1) { _, _ -> 0xFF000000.toInt() }
    val white = artworkSignature(1, 1) { _, _ -> 0xFFFFFFFF.toInt() }
    assertEquals(1, black.width)
    assertEquals(1, black.height)
    assertNotEquals(black, white)
  }
}
