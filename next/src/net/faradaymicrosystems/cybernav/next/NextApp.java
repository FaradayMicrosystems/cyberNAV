package net.faradaymicrosystems.cybernav.next;

import android.app.Application;

/** Loads OsmAnd's native map engine once per process. */
public class NextApp extends Application {

	static boolean engineLoaded;
	static String engineError;

	@Override
	public void onCreate() {
		super.onCreate();
		try {
			engineLoaded = MapEngine.loadNative(this);
			if (!engineLoaded) engineError = "MAP ENGINE DID NOT LOAD";
		} catch (Throwable t) {
			engineError = "MAP ENGINE: " + t;
		}
	}
}
