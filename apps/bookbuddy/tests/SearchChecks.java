package app.bookbuddy;

import java.util.*;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

public class SearchChecks {

  static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  static Document results(String rows) {
    return Jsoup.parse(
      "<table id='tablelibgen'>" + rows + "</table><script>new Paginator('top', 3, 25, 1)</script>",
      "https://libgen.li/"
    );
  }

  static String row(int n, String title, String author, String type, String format) {
    String id = String.format("%032x", n);
    return (
      "<tr><td><img src='/covers/123/" +
      id +
      "_small.jpg'></td><td><a href='series.php'>Series</a><a href='edition.php'>" +
      title +
      "</a><a title='" +
      type +
      "'></a></td><td>" +
      author +
      "</td><td>Press</td><td>2022</td><td>English</td><td>210</td><td>2 MB</td><td>" +
      format +
      "</td><td><a href='ads.php?md5=" +
      id +
      "'>1</a></td></tr>"
    );
  }

  public static void main(String[] args) throws Exception {
    String article = row(1, "The Mom Test", "Journal", "Journal article", "pdf");
    String exact = row(2, "The Mom Test", "Fitzpatrick, Rob", "Book", "epub");
    JSONObject mom = new BookSearch("the mom test", true, path -> results(article + exact))
      .run(1, "")
      .getJSONArray("rows")
      .getJSONObject(0);
    check(
      mom.getString("title").equals("The Mom Test") && mom.getString("author").contains("Fitzpatrick"),
      "article or series first"
    );
    check(mom.has("cover") && mom.getString("format").equals("epub"), "cover shifted columns");
    String unrelated = row(3, "Prediction of power generation", "A. Writer", "Book", "pdf");
    String target = row(
      4,
      "Power and Prediction: The Disruptive Economics of AI",
      "Ajay Agrawal",
      "Book",
      "epub"
    );
    for (String query : List.of(
      "power and prediction by ajay agarwal",
      "power and prediction ajay agarwal"
    )) {
      JSONObject batch = new BookSearch(query, false, path -> {
        if (path.contains("agarwal")) return results("");
        return results(unrelated + (path.endsWith("page=2") ? target : ""));
      }).run(1, "");
      JSONArray rows = batch.getJSONArray("rows");
      check(
        rows.length() == (query.contains(" by ") ? 2 : 1) &&
          rows.getJSONObject(0).getString("author").contains("Agrawal"),
        "author retry and dedup " + query + " " + batch
      );
      check(batch.getInt("next") == 3, "page skipped or repeated");
    }
    BookSearch audio = new BookSearch("rich dad poor dad", false, null);
    BookSearch loose = new BookSearch("library midnight", false, null);
    JSONObject novel = Catalog.item("n",true,"The Midnight Library","Matt Haig","mp3","");
    JSONObject study = Catalog.item("s",true,"Library Midnight Reading Research","Various","mp3","");
    check(loose.rank(novel).strong && loose.rank(novel).score>loose.rank(study).score,"unordered main title");
    check(AudioSources.matches("machine wells time","The Time Machine","H. G. Wells"),"unordered title and author");
    check(AudioSources.matches("prejudice pride","Pride and Prejudice","Jane Austen"),"missing conjunction");
    check(!AudioSources.matches("rich dad poor dad","Rich Dad","Poor"),"duplicate words");
    check(BookSearch.unordered("garcia cien", "Cien años de soledad","Gabriel García Márquez"),"accents");
    JSONObject match = Catalog.item("a", true, "Rich Dad Poor Dad", "Robert Kiyosaki", "m4b", "10 MB");
    JSONObject collection = Catalog.item("b", true, "Business Collection", "Various", "mp3", "5 GB");
    check(
      audio.rank(match).strong && audio.rank(match).score > audio.rank(collection).score,
      "audio title"
    );
    check(
      ArchiveAudio.display("book_title_audio_ABCD0123_1777027694920").equals("Book Title"),
      "normalize upload name"
    );
    JSONArray files = new JSONArray();
    for (String name : List.of(
      "chapter10.mp3",
      "chapter2.mp3",
      "chapter2.ogg",
      "chapter2_64.mp3",
      "private.mp3",
      "../outside.mp3"
    )) {
      files.put(
        new JSONObject()
          .put("name", name)
          .put("md5", "0123456789abcdef0123456789abcdef")
          .put("size", "512")
          .put("source", name.contains("_64") ? "derivative" : "original")
          .put("private", name.equals("private.mp3"))
      );
    }
    JSONObject meta = new JSONObject().put("files", files).put("metadata", new JSONObject());
    JSONArray tracks = ArchiveAudio.select(meta);
    check(
      tracks.length() == 2 && tracks.getJSONObject(0).getString("name").equals("chapter2.mp3"),
      "public original tracks in natural order"
    );
    meta.getJSONObject("metadata").put("access-restricted-item", "true");
    check(ArchiveAudio.select(meta).length() == 0, "exclude restricted item");
    JSONObject sameRecording = new JSONObject(match.toString()).put("source", "Duplicate");
    check(
      AudioSearch.merge("rich dad poor dad", new ArrayList<>(List.of(collection, match, sameRecording)))
        .getJSONObject(0)
        .getString("id")
        .equals(match.getString("id")),
      "combined search ranks the title first"
    );
    check(
      AudioSearch.merge(
        "rich dad poor dad",
        new ArrayList<>(List.of(collection, match, sameRecording))
      ).length() == 2,
      "same item appears once"
    );
    check(
      AudioSources.matches("The Time Machine by H G Wells", "Time Machine", "H. G. Wells"),
      "title plus author across sources"
    );
    check(
      !AudioSources.matches("Famesick", "Pride and Prejudice", "Jane Austen"),
      "reject unrelated audiobook results"
    );
    if (args.length > 0) {
      Document html = Jsoup.parse(new java.io.File(args[0]), "UTF-8", "https://audiobookbay.lu/");
      check(
        Catalog.bay(html).length() > 0 && html.selectFirst("a[href*=/page/2/]") != null,
        "audio parser"
      );
    }
    System.out.println("Search checks passed");
  }
}
