package app.bookbuddy;

import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

// Work directly on files, independent of the reader, downloads and reading history.
final class LocalCovers {

  private static final int LIMIT = 8 * 1024 * 1024;

  static byte[] thumbnail(File file, String format) throws Exception {
    if (format.equals("pdf")) {
      try (PdfRenderer pdf = Shelf.pdf(file); PdfRenderer.Page page = pdf.openPage(0)) {
        double scale = Math.min(260.0 / page.getWidth(), 380.0 / page.getHeight());
        Bitmap image = Bitmap.createBitmap(
          Math.max(1, (int) (scale * page.getWidth())),
          Math.max(1, (int) (scale * page.getHeight())),
          Bitmap.Config.ARGB_8888
        );
        try {
          image.eraseColor(Color.WHITE);
          page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
          return jpeg(image);
        } finally {
          image.recycle();
        }
      }
    }
    byte[] data;
    if (Catalog.AUDIO.contains(format)) {
      MediaMetadataRetriever m = new MediaMetadataRetriever();
      try {
        m.setDataSource(file.getPath());
        data = m.getEmbeddedPicture();
      } finally {
        m.release();
      }
    } else if (format.equals("epub") || format.equals("cbz")) {
      try (ZipFile zip = new ZipFile(file)) {
        ZipEntry cover = find(zip, format.equals("cbz"));
        if (cover == null || cover.getSize() <= 0 || cover.getSize() > LIMIT) throw new IOException(
          "No cover"
        );
        try (DataInputStream in = new DataInputStream(zip.getInputStream(cover))) {
          data = new byte[(int) cover.getSize()];
          in.readFully(data);
        }
      }
    } else throw new IOException("No cover");
    if (data == null || data.length > LIMIT) throw new IOException("No artwork");
    BitmapFactory.Options opts = new BitmapFactory.Options();
    opts.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    if (
      opts.outWidth < 32 || opts.outHeight < 32 || opts.outWidth > 16000 || opts.outHeight > 16000
    ) throw new IOException("Invalid artwork");
    opts.inJustDecodeBounds = false;
    opts.inSampleSize = 1;
    while (opts.outWidth / opts.inSampleSize > 520 || opts.outHeight / opts.inSampleSize > 760)
      opts.inSampleSize *= 2;
    Bitmap image = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    if (image == null) throw new IOException("Unreadable image");
    try {
      return jpeg(image);
    } finally {
      image.recycle();
    }
  }

  private static byte[] jpeg(Bitmap bitmap) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) throw new IOException(
      "Cannot compress"
    );
    return out.toByteArray();
  }

  private static ZipEntry find(ZipFile zip, boolean comic) throws Exception {
    ZipEntry first = null,
      opf = null,
      likely = null;
    Enumeration<? extends ZipEntry> entries = zip.entries();
    for (int i = 0; i < 20000 && entries.hasMoreElements(); i++) {
      ZipEntry entry = entries.nextElement();
      String name = entry.getName().toLowerCase(Locale.ROOT);
      if (name.endsWith(".opf")) opf = entry;
      if (name.startsWith("__macosx/") || !name.matches(".*\\.(jpe?g|png|webp)")) continue;
      if (first == null || entry.getName().compareToIgnoreCase(first.getName()) < 0) first = entry;
      if (name.matches("(.*/)?(front[-_]?)?cover([_-]?image)?\\..+")) likely = entry;
    }
    if (comic) return first;
    if (opf != null && opf.getSize() > 0 && opf.getSize() <= 512000) {
      try (InputStream in = zip.getInputStream(opf)) {
        Element doc = Jsoup.parse(in, null, "", Parser.xmlParser());
        Element meta = doc.selectFirst("meta[name=cover]");
        for (Element item : doc.select("manifest > item[href]")) {
          if (
            !item.attr("properties").contains("cover-image") &&
            !(meta != null && item.id().equals(meta.attr("content")))
          ) continue;
          String base = opf.getName();
          String href = android.net.Uri.decode(item.attr("href"));
          ZipEntry entry = zip.getEntry(base.substring(0, base.lastIndexOf('/') + 1) + href);
          if (entry != null) return entry;
        }
      }
    }
    return likely;
  }
}
