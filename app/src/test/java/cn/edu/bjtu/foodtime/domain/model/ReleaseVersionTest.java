package cn.edu.bjtu.foodtime.domain.model;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReleaseVersionTest {
  @Test public void testingNamesKeepTheirSuffixAndExplicitLabel(){
    assertEquals("v2.0.0α（测试版）",ReleaseVersion.display("2.0.0α"));
    assertEquals("v2.0.0β（测试版）",ReleaseVersion.display("2.0.0β"));
    assertEquals("v2.0.0",ReleaseVersion.display("2.0.0"));
  }
  @Test public void testingUpdateIsOptionalEvenIfServerMinimumIsMisconfigured(){
    for(String name:new String[]{"2.0.0α","2.0.0β","2.0.0-alpha"})
      assertFalse(ReleaseVersion.forced(new Models.AppRelease(23,name,"https://example.test/app.apk","",23),22));
  }
  @Test public void formalMinimumPolicyIsPreserved(){
    assertTrue(ReleaseVersion.forced(new Models.AppRelease(24,"2.0.0","https://example.test/app.apk","",24),23));
    assertFalse(ReleaseVersion.forced(new Models.AppRelease(24,"2.0.0","https://example.test/app.apk","",0),23));
  }
  @Test public void formatNotesTurnsEscapedNewlinesIntoCleanUserLines(){
    assertEquals("改善了私信体验。\n添加了投票功能。",
        ReleaseVersion.formatNotes("改善了私信体验。\\n添加了投票功能。"));
    assertEquals("建议更新到最新版本，获得最新功能与修复。",ReleaseVersion.formatNotes("   "));
  }
}
