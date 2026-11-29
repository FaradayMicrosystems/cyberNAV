package net.faradaymicrosystems.cybernav.next;

import android.content.Context;

import net.osmand.core.android.AtlasMapRendererView;
import net.osmand.core.android.CoreResourcesFromAndroidAssets;
import net.osmand.core.android.MapRendererView;
import net.osmand.core.android.NativeCore;
import net.osmand.core.jni.FColorARGB;
import net.osmand.core.jni.FColorRGB;
import net.osmand.core.jni.IMapTiledDataProvider;
import net.osmand.core.jni.IRasterMapLayerProvider;
import net.osmand.core.jni.Map3DObjectsTiledProvider;
import net.osmand.core.jni.MapPresentationEnvironment;
import net.osmand.core.jni.MapPrimitivesProvider;
import net.osmand.core.jni.MapPrimitiviser;
import net.osmand.core.jni.MapRasterLayerProvider_Software;
import net.osmand.core.jni.MapStylesCollection;
import net.osmand.core.jni.ObfMapObjectsProvider;
import net.osmand.core.jni.ObfsCollection;
import net.osmand.core.jni.QStringStringHash;
import net.osmand.core.jni.ResolvedMapStyle;

import java.io.File;

/**
 * OsmAnd's OpenGL map engine set up for cyberNAV, without any of OsmAnd's app code.
 * Same chain OsmAnd's MapRendererContext builds: offline maps (.obf) -> map objects -> primitives
 * (styled by the cyberNAV night style bundled in the engine) -> raster map layer + 3D buildings.
 * No labels or icons (no symbols provider): the Phosphor HUD night map has none.
 */
final class MapEngine {

	static final int ROAD = 0xFFB8FF7A;
	static final int ROUTE = 0xFFFFDF3D;
	static final int ALERT = 0xFFFF5A44;
	static final int SIDE = 0xFF668E44;

	private static final int MAP_LAYER = 0;

	static boolean loadNative(Context context) {
		if (NativeCore.isLoaded()) return true;
		CoreResourcesFromAndroidAssets assets = CoreResourcesFromAndroidAssets.loadFromCurrentApplication(context);
		return NativeCore.load(assets, "");
	}

	private final float density;
	private final ObfsCollection obfs;
	private final MapStylesCollection styles;
	private final ResolvedMapStyle style;
	private final MapPresentationEnvironment environment;
	// The engine keeps only native references: these fields stop Java from freeing them
	private MapPrimitiviser primitiviser;
	private ObfMapObjectsProvider objects;
	private MapPrimitivesProvider primitives;
	private IRasterMapLayerProvider raster;
	private IMapTiledDataProvider buildings;

	MapEngine(Context context, File mapsDir, float density) {
		this.density = density;
		obfs = new ObfsCollection();
		obfs.setIndexCacheFile(new File(context.getCacheDir(), "ind_core.cache").getAbsolutePath());
		obfs.addDirectory(mapsDir.getAbsolutePath(), false);
		styles = new MapStylesCollection();
		style = styles.getResolvedStyleByName("default");
		if (style == null) throw new IllegalStateException("map style 'default' not found in the engine");
		environment = new MapPresentationEnvironment(style, density, 1.0f, 1.0f);
		QStringStringHash settings = new QStringStringHash();
		settings.set("nightMode", "true");
		settings.set("show3DbuildingParts", "true");
		environment.setSettings(settings);
		createProviders();
	}

	private float referenceTileSize() {
		return 256 * Math.max(1, density);
	}

	private void createProviders() {
		primitiviser = new MapPrimitiviser(environment);
		objects = new ObfMapObjectsProvider(obfs, ObfMapObjectsProvider.Mode.BinaryMapObjectsAndRoads, 2);
		primitives = new MapPrimitivesProvider(objects, primitiviser, (int) referenceTileSize(),
				MapPrimitivesProvider.Mode.WithSurface);
		raster = new MapRasterLayerProvider_Software(primitives, true, false, true);
		buildings = new Map3DObjectsTiledProvider(primitives, environment, true, rgb(ROAD));
	}

	/** Puts the map onto a renderer view: black ground, sky and fog, wireframe buildings. */
	void attach(MapRendererView view) {
		if (view instanceof AtlasMapRendererView) {
			((AtlasMapRendererView) view).setReferenceTileSizeOnScreenInPixels(referenceTileSize());
		}
		view.resetMapLayerProvider(MAP_LAYER);
		view.setMapLayerProvider(MAP_LAYER, raster);
		view.setMap3DObjectsProvider(buildings);
		view.set3DBuildingsAlpha(1.0f);
		view.set3DBuildingsDetalization(2);
		FColorRGB black = rgb(0xFF000000);
		view.setBackgroundColor(black);
		view.setSkyColor(black);
		view.setFogColor(black);
	}

	/** After a map download: read the maps folder again and rebuild the layers. */
	void reload(MapRendererView view) {
		createProviders();
		attach(view);
	}

	static FColorRGB rgb(int c) {
		return new FColorRGB((c >> 16 & 0xff) / 255f, (c >> 8 & 0xff) / 255f, (c & 0xff) / 255f);
	}

	static FColorARGB argb(int c) {
		return new FColorARGB((c >>> 24) / 255f, (c >> 16 & 0xff) / 255f, (c >> 8 & 0xff) / 255f, (c & 0xff) / 255f);
	}
}
