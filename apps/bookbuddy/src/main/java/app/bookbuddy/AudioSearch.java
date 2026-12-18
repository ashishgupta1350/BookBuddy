package app.bookbuddy;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class AudioSearch {

  interface Search {
    JSONArray run() throws Exception;
  }

  private record Source(String name, Search search) {}

  private static final ExecutorService POOL = Executors.newFixedThreadPool(10);

  static JSONObject run(String query, String gutenberg, String openAudio) throws Exception {
    if (ArchiveAudio.norm(query).isEmpty() || query.length() > 160) throw new IOException(
      "Enter a title or author"
    );
    List<Source> sources = List.of(
      new Source("Internet Archive", () -> ArchiveAudio.search(query, 1, "").getJSONArray("rows")),
      new Source("LibriVox", () -> AudioSources.librivox(query)),
      new Source("Project Gutenberg", () -> AudioSources.gutenberg(query, gutenberg, openAudio)),
      new Source("Find Audiobook", () -> AudioSources.find(query)),
      new Source("AudioBookBay", () ->
        Catalog.searchPage(true, query, 1, "", false).getJSONArray("rows")
      )
    );
    List<Callable<JSONArray>> jobs = new ArrayList<>();
    for (Source source : sources) jobs.add(source.search()::run);
    List<Future<JSONArray>> batches = POOL.invokeAll(jobs, 11, TimeUnit.SECONDS);
    JSONArray unavailable = new JSONArray();
    List<JSONObject> rows = new ArrayList<>();
    for (int i = 0; i < batches.size(); i++) {
      Source source = sources.get(i);
      try {
        JSONArray batch = batches.get(i).get();
        for (int k = 0; k < batch.length(); k++) {
          JSONObject hit = batch.getJSONObject(k);
          if (!hit.has("source")) hit.put("source", source.name());
          rows.add(hit);
        }
      } catch (ExecutionException | CancellationException e) {
        unavailable.put(source.name());
      }
    }
    JSONArray merged = merge(query, rows);
    if (unavailable.length() == sources.size()) throw new IOException(
      "Audiobook catalogs could not be reached. Check your connection and retry."
    );
    return new JSONObject()
      .put("rows", merged)
      .put("next", 0)
      .put("terms", "")
      .put("unavailable", unavailable);
  }

  static JSONArray merge(String query, List<JSONObject> rows) {
    BookSearch ranking = new BookSearch(query, false, null);
    rows.sort(
      Comparator.comparingInt((JSONObject row) -> {
        int score = ranking.rank(row).score;
        if (row.optBoolean("broadened")) score += 370;
        if (row.optBoolean("archive") || row.has("direct")) score += 45;
        if (row.optString("author").isEmpty()) score -= 15;
        return score;
      }).reversed()
    );
    Set<String> ids = new HashSet<>();
    JSONArray result = new JSONArray();
    for (JSONObject row : rows) if (ids.add(row.optString("id"))) result.put(row);
    return result;
  }
}
