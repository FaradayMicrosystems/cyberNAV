package net.faradaymicrosystems.cybernav.next;

import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.binary.RouteDataObject;
import net.osmand.data.LatLon;
import net.osmand.router.RoutePlannerFrontEnd;
import net.osmand.router.RouteResultPreparation;
import net.osmand.router.RouteResultPreparation.RouteCalcResult;
import net.osmand.router.RouteSegmentResult;
import net.osmand.router.RoutingConfiguration;
import net.osmand.router.RoutingContext;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/** Offline car routing with OsmAnd's Java router (OsmAnd-java), straight from the .obf maps. */
final class Router {

	static final class Result {
		final List<int[]> points31 = new ArrayList<>();
		float meters;
		float seconds;
		String error;
		long calcMillis;
	}

	static Result route(File mapsDir, LatLon start, LatLon end) {
		Result out = new Result();
		long t0 = System.currentTimeMillis();
		List<BinaryMapIndexReader> readers = new ArrayList<>();
		try {
			RouteResultPreparation.PRINT_TO_CONSOLE_ROUTE_INFORMATION = false;
			File[] files = mapsDir.listFiles((d, n) -> n.endsWith(".obf"));
			if (files == null || files.length == 0) {
				out.error = "NO MAP DOWNLOADED";
				return out;
			}
			for (File f : files) readers.add(new BinaryMapIndexReader(new RandomAccessFile(f, "r"), f));
			RoutingConfiguration config = RoutingConfiguration.getDefault()
					.build("car", new RoutingConfiguration.RoutingMemoryLimits(256, 256));
			RoutePlannerFrontEnd planner = new RoutePlannerFrontEnd();
			RoutingContext ctx = planner.buildRoutingContext(config, null,
					readers.toArray(new BinaryMapIndexReader[0]), RoutePlannerFrontEnd.RouteCalculationMode.NORMAL);
			RouteCalcResult res = planner.searchRoute(ctx, start, end, new ArrayList<>());
			if (res == null || !res.isCorrect() || res.getList() == null || res.getList().isEmpty()) {
				out.error = res != null && res.getError() != null ? res.getError() : "NO ROUTE FOUND";
				return out;
			}
			for (RouteSegmentResult seg : res.getList()) {
				RouteDataObject o = seg.getObject();
				int s = seg.getStartPointIndex(), e = seg.getEndPointIndex();
				int step = s <= e ? 1 : -1;
				for (int i = s; i != e + step; i += step) {
					out.points31.add(new int[]{o.getPoint31XTile(i), o.getPoint31YTile(i)});
				}
				out.meters += seg.getDistance();
				out.seconds += seg.getSegmentTime();
			}
		} catch (Throwable t) {
			out.error = "ROUTER: " + t.getClass().getSimpleName() + " " + t.getMessage();
		} finally {
			for (BinaryMapIndexReader r : readers) {
				try { r.close(); } catch (Exception ignored) { }
			}
			out.calcMillis = System.currentTimeMillis() - t0;
		}
		return out;
	}
}
