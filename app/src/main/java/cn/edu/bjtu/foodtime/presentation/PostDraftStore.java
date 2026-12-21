package cn.edu.bjtu.foodtime.presentation;

import android.content.Context;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPollInput;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** One active post draft per account on this device; images are app-private file paths. */
final class PostDraftStore {
  record Draft(String title, String content, String linkedDishId,
               List<String> images, CommunityPollInput poll, long updatedAt, long revision) {
    Draft(String title, String content, String linkedDishId,
        List<String> images, long updatedAt, long revision) {
      this(title, content, linkedDishId, images, null, updatedAt, revision);
    }
  }

  private static final String FILE = "draft.json";
  private PostDraftStore() {}

  static synchronized boolean save(MainActivity activity, String ownerId, String title,
      String content, String linkedDishId, List<String> images) {
    return save(activity, ownerId, title, content, linkedDishId, images, null);
  }

  static synchronized boolean save(MainActivity activity, String ownerId, String title,
      String content, String linkedDishId, List<String> images, CommunityPollInput poll) {
    if (ownerId == null || ownerId.isBlank()) return false;
    File directory = directory(activity, ownerId);
    if (title.isBlank() && content.isBlank() && images.isEmpty() && !hasPollContent(poll)) {
      File target = new File(directory, FILE);
      return !target.exists() || target.delete();
    }
    if (!directory.exists() && !directory.mkdirs()) return false;
    Draft existing = load(activity, ownerId);
    try {
      JSONObject json = new JSONObject();
      json.put("schemaVersion", 1);
      json.put("title", title);
      json.put("content", content);
      json.put("linkedDishId", linkedDishId == null ? "" : linkedDishId);
      JSONArray paths = new JSONArray();
      for (String image : images) if (image != null && !image.isBlank()) paths.put(image);
      json.put("images", paths);
      if (hasPollContent(poll)) {
        JSONObject pollJson = new JSONObject();
        pollJson.put("question", poll.question() == null ? "" : poll.question());
        JSONArray pollOpts = new JSONArray();
        for (String opt : poll.options()) pollOpts.put(opt == null ? "" : opt);
        pollJson.put("options", pollOpts);
        json.put("poll", pollJson);
      }
      json.put("updatedAt", System.currentTimeMillis());
      json.put("revision", (existing == null ? 0 : existing.revision()) + 1);
      File temporary = new File(directory, FILE + ".tmp");
      try {
        try (FileOutputStream output = new FileOutputStream(temporary)) {
          output.write(json.toString().getBytes(StandardCharsets.UTF_8));
          output.getFD().sync();
        }
        File target = new File(directory, FILE);
        try {
          java.nio.file.Files.move(temporary.toPath(), target.toPath(),
              java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
          java.nio.file.Files.move(temporary.toPath(), target.toPath(),
              java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return true;
      } finally {
        if (temporary.exists()) temporary.delete();
      }
    } catch (IOException | org.json.JSONException ignored) {
      return false;
    }
  }

  /** A discarded edit must not remove a photo still used by a committed draft. */
  static synchronized boolean references(Context context, String reference) {
    File[] owners = new File(context.getFilesDir(), "post-drafts").listFiles();
    if (owners != null) for (File owner : owners) {
      Draft saved = load(context, owner.getName());
      if (saved != null && saved.images().contains(reference)) return true;
    }
    return false;
  }

  static synchronized Draft load(Context context, String ownerId) {
    if (ownerId == null || ownerId.isBlank()) return null;
    File file = new File(directory(context, ownerId), FILE);
    if (!file.isFile()) return null;
    try {
      String text = new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
      JSONObject json = new JSONObject(text);
      List<String> images = new ArrayList<>();
      JSONArray paths = json.optJSONArray("images");
      if (paths != null) for (int i = 0; i < paths.length(); i++) {
        String path = paths.optString(i, "");
        if (!path.isBlank()) images.add(path);
      }
      CommunityPollInput poll = null;
      JSONObject pollObj = json.optJSONObject("poll");
      if (pollObj != null) {
        List<String> opts = new ArrayList<>();
        JSONArray pollOpts = pollObj.optJSONArray("options");
        if (pollOpts != null) {
          for (int i = 0; i < pollOpts.length(); i++) opts.add(pollOpts.optString(i, ""));
        }
        CommunityPollInput parsed = new CommunityPollInput(pollObj.optString("question", ""), opts);
        if (hasPollContent(parsed)) poll = parsed;
      }
      return new Draft(json.optString("title", ""), json.optString("content", ""),
          json.optString("linkedDishId", ""), List.copyOf(images), poll,
          json.optLong("updatedAt", 0), json.optLong("revision", 0));
    } catch (IOException | org.json.JSONException failure) {
      return null;
    }
  }

  private static boolean hasPollContent(CommunityPollInput poll) {
    if (poll == null) return false;
    if (poll.question() != null && !poll.question().isBlank()) return true;
    for (String opt : poll.options()) {
      if (opt != null && !opt.isBlank()) return true;
    }
    return false;
  }

  static synchronized void delete(Context context, String ownerId) {
    if (ownerId == null || ownerId.isBlank()) return;
    new File(directory(context, ownerId), FILE).delete();
    new File(directory(context, ownerId), FILE + ".tmp").delete();
  }

  /** Account deletion: remove metadata and the private image copies owned by the draft directory. */
  static synchronized void purge(Context context, String ownerId) {
    if (ownerId == null || ownerId.isBlank()) return;
    deleteTree(directory(context, ownerId));
  }

  private static File directory(Context context, String ownerId) {
    String safe = ownerId.replaceAll("[^A-Za-z0-9_-]", "_");
    return new File(new File(context.getFilesDir(), "post-drafts"), safe);
  }

  private static void deleteTree(File file) {
    if (file == null || !file.exists()) return;
    File[] children = file.listFiles();
    if (children != null) for (File child : children) deleteTree(child);
    file.delete();
  }
}
