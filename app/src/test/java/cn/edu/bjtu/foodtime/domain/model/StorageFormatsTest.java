package cn.edu.bjtu.foodtime.domain.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StorageFormatsTest {
  @Test
  public void formatsByteSizesInMbAndGbWithoutBinaryMibUnits() {
    assertEquals("0 MB", StorageFormats.formatBytes(0));
    assertEquals("0.1 MB", StorageFormats.formatBytes(12_000));
    assertEquals("8.2 MB", StorageFormats.formatBytes(8_200_000));
    assertEquals("145.6 MB", StorageFormats.formatBytes(145_600_000));
    assertEquals("1.05 GB", StorageFormats.formatBytes(1_050_000_000));
    assertEquals("2.48 GB", StorageFormats.formatBytes(2_480_000_000L));
    assertEquals("1.2 MB/s", StorageFormats.formatSpeed(1_200_000));
  }
}
