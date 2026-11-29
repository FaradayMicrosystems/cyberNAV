package net.faradaymicrosystems.cybernav.next;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** OsmAnd's offline map files: the list from its download server, and download + unzip. */
final class MapPacks {

	private static final String SERVER = "https://download.osmand.net";
	private static final String CLIENT = "osmandver=" + enc("cyberNAV-next");

	static final class Pack {
		String file;       // e.g. Australia_queensland_australia-oceania_2.obf.zip
		String title;      // e.g. AUSTRALIA QUEENSLAND
		String sizeMb;
		@Override public String toString() { return title + "  " + sizeMb + " MB"; }
	}

	interface Progress { void update(int percent); }

	static List<Pack> list() throws Exception {
		List<Pack> out = new ArrayList<>();
		HttpURLConnection c = open(SERVER + "/get_indexes?gzip&" + CLIENT);
		try (InputStream in = new GZIPInputStream(new BufferedInputStream(c.getInputStream()))) {
			XmlPullParser p = Xml.newPullParser();
			p.setInput(in, "UTF-8");
			for (int ev = p.next(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
				if (ev != XmlPullParser.START_TAG || !"map".equals(p.getAttributeValue(null, "type"))) continue;
				String name = p.getAttributeValue(null, "name");
				if (name == null || !name.endsWith(".obf.zip") || name.startsWith("World_")) continue;
				Pack pk = new Pack();
				pk.file = name;
				pk.title = name.replace("_2.obf.zip", "").replace(".obf.zip", "").replace('_', ' ').toUpperCase();
				String size = p.getAttributeValue(null, "size");
				pk.sizeMb = size != null ? size : "?";
				out.add(pk);
			}
		} finally {
			c.disconnect();
		}
		out.sort((a, b) -> a.title.compareTo(b.title));
		return out;
	}

	/** Downloads one map and unzips its .obf into mapsDir. Returns the .obf file. */
	static File download(Pack pack, File mapsDir, Progress progress) throws Exception {
		HttpURLConnection c = open(SERVER + "/download?event=2&" + CLIENT + "&file=" + enc(pack.file));
		long total = c.getContentLengthLong();
		File obf = null;
		try (InputStream raw = new BufferedInputStream(c.getInputStream());
		     CountingStream counted = new CountingStream(raw, total, progress);
		     ZipInputStream zip = new ZipInputStream(counted)) {
			ZipEntry e;
			byte[] buf = new byte[1 << 16];
			while ((e = zip.getNextEntry()) != null) {
				String n = new File(e.getName()).getName();
				if (!n.endsWith(".obf")) continue;
				File tmp = new File(mapsDir, n + ".part");
				try (OutputStream out = new FileOutputStream(tmp)) {
					for (int r; (r = zip.read(buf)) > 0; ) out.write(buf, 0, r);
				}
				obf = new File(mapsDir, n);
				if (!tmp.renameTo(obf)) throw new IllegalStateException("could not save " + n);
			}
		} finally {
			c.disconnect();
		}
		if (obf == null) throw new IllegalStateException("no map in the download");
		return obf;
	}

	private static HttpURLConnection open(String url) throws Exception {
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		c.setConnectTimeout(20000);
		c.setReadTimeout(60000);
		c.setRequestProperty("User-Agent", "cyberNAV-next (Android)");
		if (c.getResponseCode() != 200) throw new IllegalStateException("server said " + c.getResponseCode());
		return c;
	}

	private static String enc(String s) {
		try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
	}

	private static final class CountingStream extends java.io.FilterInputStream {
		private final long total;
		private final Progress progress;
		private long done;
		private int last = -1;

		CountingStream(InputStream in, long total, Progress progress) {
			super(in);
			this.total = total;
			this.progress = progress;
		}

		@Override public int read() throws java.io.IOException {
			int b = super.read();
			if (b >= 0) count(1);
			return b;
		}

		@Override public int read(byte[] b, int off, int len) throws java.io.IOException {
			int n = super.read(b, off, len);
			if (n > 0) count(n);
			return n;
		}

		private void count(int n) {
			done += n;
			if (total > 0) {
				int pc = (int) (done * 100 / total);
				if (pc != last) { last = pc; progress.update(pc); }
			}
		}
	}
}
