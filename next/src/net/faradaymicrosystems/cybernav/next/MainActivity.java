package net.faradaymicrosystems.cybernav.next;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;

import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.core.android.AtlasMapRendererView;
import net.osmand.core.jni.PointI;
import net.osmand.core.jni.QVectorPointI;
import net.osmand.core.jni.VectorLineBuilder;
import net.osmand.core.jni.VectorLinesCollection;
import net.osmand.core.jni.ZoomLevel;
import net.osmand.data.LatLon;
import net.osmand.util.MapUtils;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Engine test: OsmAnd's map engine and router under a screen that is entirely ours.
 * Shows the cyberNAV night map with wireframe buildings in a 45° chase view that follows GPS and
 * turns with the direction of travel; long-press anywhere to route there with OsmAnd's offline router.
 */
public class MainActivity extends Activity implements LocationListener, HudView.Listener {

	private static final float CHASE_ELEVATION = 45f;
	private static final float DRIVE_ZOOM = 17f;

	private final Handler ui = new Handler(Looper.getMainLooper());
	private final ExecutorService bg = Executors.newSingleThreadExecutor();

	private File mapsDir;
	private AtlasMapRendererView map;
	private MapEngine engine;
	private HudView hud;
	private LocationManager gps;
	private Location fix;
	private boolean follow = true;
	private float zoom = DRIVE_ZOOM;
	private VectorLinesCollection routeLines;
	private boolean busy;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		mapsDir = new File(getFilesDir(), "maps");
		mapsDir.mkdirs();

		FrameLayout root = new FrameLayout(this);
		root.setBackgroundColor(0xFF000000);
		setContentView(root);
		hud = new HudView(this, this);

		if (!NextApp.engineLoaded) {
			root.addView(hud, match());
			alert(NextApp.engineError != null ? NextApp.engineError : "MAP ENGINE DID NOT LOAD");
			return;
		}
		try {
			map = new AtlasMapRendererView(this);
			root.addView(map, match());
			root.addView(hud, match());
			File shaders = new File(getCacheDir(), "shaders");
			shaders.mkdirs();
			map.setupOptions.setPathToOpenGLShadersCache(shaders.getAbsolutePath());
			map.setupOptions.setMaxNumberOfRasterMapLayersInBatch(4);
			map.setupRenderer(this, 0, 0, null);
			map.setMinZoomLevel(ZoomLevel.swigToEnum(2));
			map.setMaxZoomLevel(ZoomLevel.swigToEnum(21));
			map.setFlatEarth(true);
			map.setAzimuth(0);
			map.setElevationAngle(CHASE_ELEVATION);
			map.setZoom(zoom);
			engine = new MapEngine(this, mapsDir, getResources().getDisplayMetrics().density);
			engine.attach(map);
		} catch (Throwable t) {
			alert("ENGINE SETUP: " + t);
			return;
		}
		setupGestures();
		hud.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeTargetLow());
		File[] maps = mapsDir.listFiles((d, n) -> n.endsWith(".obf"));
		if (maps == null || maps.length == 0) {
			say("NO MAP YET  //  TAP MAPS TO DOWNLOAD ONE");
		} else {
			say(maps.length + " MAP(S) LOADED  //  WAITING FOR GPS");
			centreOnMap(maps[0]);
		}
		if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
			requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
		}
	}

	private static FrameLayout.LayoutParams match() {
		return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
	}

	/** Chase cam: your position sits low on the screen with the road ahead filling the view. */
	private void placeTargetLow() {
		if (map == null || hud.getWidth() == 0) return;
		map.setMapTargetPixelCoordinates(new PointI(hud.getWidth() / 2, (int) (hud.getHeight() * 0.68f)));
	}

	// ---- GPS ----

	@Override
	protected void onResume() {
		super.onResume();
		if (map != null) map.handleOnResume();
		startGps();
	}

	@Override
	protected void onPause() {
		super.onPause();
		if (gps != null) gps.removeUpdates(this);
		if (map != null) map.handleOnPause();
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		if (map != null) map.handleOnDestroy();
		bg.shutdownNow();
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
		startGps();
	}

	private void startGps() {
		if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
		gps = (LocationManager) getSystemService(LOCATION_SERVICE);
		try {
			gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
			Location last = gps.getLastKnownLocation(LocationManager.GPS_PROVIDER);
			if (last != null) onLocationChanged(last);
		} catch (Exception e) {
			say("GPS: " + e.getMessage());
		}
	}

	@Override
	public void onLocationChanged(Location l) {
		fix = l;
		hud.speed = l.hasSpeed() ? String.valueOf(Math.round(l.getSpeed() * 3.6f)) : "--";
		if (map != null) {
			PointI p = point31(l.getLatitude(), l.getLongitude());
			map.setMyLocationCircleColor(MapEngine.argb(MapEngine.ROUTE));
			map.setMyLocationCirclePosition(p);
			map.setMyLocationCircleRadius(4f);
			if (follow) {
				map.setTarget(p);
				// Map turns with the direction of travel (only when actually moving: heading is noise when parked)
				if (l.hasBearing() && l.getSpeed() > 1.5f) map.setAzimuth(l.getBearing());
			}
		}
		if (!busy && hud.status.contains("GPS")) say("GPS LOCK  //  " + String.format(Locale.US, "%.5f %.5f", l.getLatitude(), l.getLongitude()));
		hud.invalidate();
	}

	@Override public void onStatusChanged(String provider, int status, Bundle extras) { }
	@Override public void onProviderEnabled(String provider) { }
	@Override public void onProviderDisabled(String provider) { say("GPS IS OFF"); }

	// ---- Gestures: drag pans, pinch zooms, two-finger twist rotates, long-press routes ----

	private void setupGestures() {
		GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
			@Override
			public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
				follow = false;
				PointI target = map.getTargetScreenPosition();
				PointI to = new PointI();
				if (map.getLocationFromElevatedPoint(new PointI((int) (target.getX() + dx), (int) (target.getY() + dy)), to)) {
					map.setTarget(to);
				}
				return true;
			}

			@Override
			public void onLongPress(MotionEvent e) {
				PointI to = new PointI();
				if (map.getLocationFromElevatedPoint(new PointI((int) e.getX(), (int) e.getY()), to)) routeTo(to);
			}

			@Override
			public boolean onDoubleTap(MotionEvent e) {
				zoom = Math.min(21, zoom + 1);
				map.setZoom(zoom);
				return true;
			}
		});
		ScaleGestureDetector pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
			@Override
			public boolean onScale(ScaleGestureDetector d) {
				zoom = Math.max(3, Math.min(21, zoom + (float) (Math.log(d.getScaleFactor()) / Math.log(2))));
				map.setZoom(zoom);
				return true;
			}
		});
		hud.setOnTouchListener((v, e) -> {
			if (hud.isOnButton(e.getX(), e.getY()) && e.getPointerCount() == 1) {
				hud.handleTap(e);
				return true;
			}
			pinch.onTouchEvent(e);
			if (!pinch.isInProgress()) gestures.onTouchEvent(e);
			return true;
		});
	}

	@Override
	public void onButton(String id) {
		switch (id) {
			case "maps": showMaps(); break;
			case "follow":
				follow = true;
				zoom = DRIVE_ZOOM;
				map.setZoom(zoom);
				map.setElevationAngle(CHASE_ELEVATION);
				if (fix != null) onLocationChanged(fix);
				say("FOLLOWING");
				break;
			case "clear": clearRoute(); break;
		}
	}

	// ---- Routing ----

	private void routeTo(PointI dest31) {
		if (busy) return;
		LatLon end = latLon(dest31);
		LatLon start;
		if (fix != null) {
			start = new LatLon(fix.getLatitude(), fix.getLongitude());
		} else {
			// No GPS (e.g. indoors): route from the middle of the screen, so the router can still be tested
			start = latLon(map.getTarget());
		}
		busy = true;
		say("CALCULATING ROUTE…");
		bg.execute(() -> {
			Router.Result r = Router.route(mapsDir, start, end);
			ui.post(() -> {
				busy = false;
				if (r.error != null) {
					alert(r.error.toUpperCase(Locale.US));
					return;
				}
				drawRoute(r.points31);
				int mins = Math.round(r.seconds / 60f);
				hud.routeLine = String.format(Locale.US, "ROUTE %.1f KM  //  %d MIN", r.meters / 1000f, mins);
				say(String.format(Locale.US, "ROUTE OK  //  CALCULATED IN %.1f S  //  %d POINTS", r.calcMillis / 1000f, r.points31.size()));
			});
		});
	}

	private void drawRoute(List<int[]> pts) {
		clearRouteLine();
		QVectorPointI q = new QVectorPointI();
		for (int[] p : pts) q.add(new PointI(p[0], p[1]));
		routeLines = new VectorLinesCollection();
		new VectorLineBuilder()
				.setPoints(q)
				.setIsHidden(false)
				.setLineId(1)
				.setLineWidth(14f * getResources().getDisplayMetrics().density)
				.setFillColor(MapEngine.argb(MapEngine.ROUTE))
				.setApproximationEnabled(false)
				.setBaseOrder(-100000)
				.buildAndAddToCollection(routeLines);
		map.addSymbolsProvider(routeLines);
	}

	private void clearRouteLine() {
		if (routeLines != null) {
			map.removeSymbolsProvider(routeLines);
			routeLines = null;
		}
	}

	private void clearRoute() {
		clearRouteLine();
		hud.routeLine = "NO ROUTE";
		say("ROUTE CLEARED");
	}

	// ---- Map downloads ----

	private void showMaps() {
		if (busy) return;
		busy = true;
		say("FETCHING MAP LIST…");
		bg.execute(() -> {
			try {
				List<MapPacks.Pack> packs = MapPacks.list();
				ui.post(() -> { busy = false; pickMap(packs); });
			} catch (Exception e) {
				ui.post(() -> { busy = false; alert("MAP LIST: " + e.getMessage()); });
			}
		});
	}

	private void pickMap(List<MapPacks.Pack> all) {
		LinearLayout box = new LinearLayout(this);
		box.setOrientation(LinearLayout.VERTICAL);
		EditText filter = new EditText(this);
		filter.setHint("FILTER, E.G. QUEENSLAND");
		filter.setSingleLine();
		ListView list = new ListView(this);
		List<MapPacks.Pack> shown = new ArrayList<>(all);
		ArrayAdapter<MapPacks.Pack> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, shown);
		list.setAdapter(adapter);
		box.addView(filter);
		box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
				.setTitle("DOWNLOAD A MAP")
				.setView(box)
				.setNegativeButton("CANCEL", null)
				.create();
		filter.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
			@Override public void afterTextChanged(Editable s) {
				String q = s.toString().trim().toUpperCase(Locale.US);
				shown.clear();
				for (MapPacks.Pack p : all) if (q.isEmpty() || p.title.contains(q)) shown.add(p);
				adapter.notifyDataSetChanged();
			}
		});
		list.setOnItemClickListener((parent, view, pos, id) -> {
			dialog.dismiss();
			download(shown.get(pos));
		});
		dialog.show();
	}

	private void download(MapPacks.Pack pack) {
		busy = true;
		say("DOWNLOADING " + pack.title + "  0%");
		bg.execute(() -> {
			try {
				File obf = MapPacks.download(pack, mapsDir,
						pc -> ui.post(() -> say("DOWNLOADING " + pack.title + "  " + pc + "%")));
				ui.post(() -> {
					busy = false;
					engine.reload(map);
					centreOnMap(obf);
					say(pack.title + " READY  //  LONG-PRESS TO ROUTE");
				});
			} catch (Exception e) {
				ui.post(() -> { busy = false; alert("DOWNLOAD: " + e.getMessage()); });
			}
		});
	}

	/** Without GPS, start over the middle of the downloaded map. */
	private void centreOnMap(File obf) {
		if (fix != null) return;
		try (RandomAccessFile raf = new RandomAccessFile(obf, "r")) {
			BinaryMapIndexReader r = new BinaryMapIndexReader(raf, obf);
			if (!r.getMapIndexes().isEmpty() && !r.getMapIndexes().get(0).getRoots().isEmpty()) {
				BinaryMapIndexReader.MapRoot root = r.getMapIndexes().get(0).getRoots().get(0);
				map.setTarget(new PointI((int) (((long) root.getLeft() + root.getRight()) / 2),
						(int) (((long) root.getTop() + root.getBottom()) / 2)));
				zoom = 13;
				map.setZoom(zoom);
			}
		} catch (Exception e) {
			say("MAP READ: " + e.getMessage());
		}
	}

	// ---- helpers ----

	private void say(String s) {
		hud.status = s;
		hud.statusAlert = false;
		hud.invalidate();
	}

	private void alert(String s) {
		hud.status = s;
		hud.statusAlert = true;
		hud.invalidate();
	}

	private static PointI point31(double lat, double lon) {
		return new PointI(MapUtils.get31TileNumberX(lon), MapUtils.get31TileNumberY(lat));
	}

	private static LatLon latLon(PointI p) {
		return new LatLon(MapUtils.get31LatitudeY(p.getY()), MapUtils.get31LongitudeX(p.getX()));
	}
}
