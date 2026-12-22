package cn.edu.bjtu.foodtime.domain.model;

/** Display stages never decide upgrade order; Android versionCode remains authoritative. */
public final class ReleaseVersion {
  public static boolean testing(String name) {
    return name!=null&&!name.isBlank()&&!name.matches("[0-9]+\\.[0-9]+\\.[0-9]+");
  }
  public static String display(String name) {return "v"+name+(testing(name)?"（测试版）":"");}
  public static boolean forced(Models.AppRelease release,int installedCode) {
    return !testing(release.versionName())&&release.minVersionCode()>installedCode;
  }
  /** Normalizes escaped newline literals from release env config into readable user-facing lines. */
  public static String formatNotes(String raw) {
    if (raw == null || raw.isBlank()) return "建议更新到最新版本，获得最新功能与修复。";
    String normalized = raw.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\r\n", "\n").trim();
    return normalized.isEmpty() ? "建议更新到最新版本，获得最新功能与修复。" : normalized;
  }
  private ReleaseVersion(){}
}
