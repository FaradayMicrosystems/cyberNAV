package net.faradaymicrosystems.cybernav.next;

import net.osmand.data.LatLon;

import java.io.File;

/** RouteCheck <maps dir> <lat1> <lon1> <lat2> <lon2>: routes with the app's Router, fails if no route. */
public class RouteCheck {
	public static void main(String[] a) {
		Router.Result r = Router.route(new File(a[0]),
				new LatLon(Double.parseDouble(a[1]), Double.parseDouble(a[2])),
				new LatLon(Double.parseDouble(a[3]), Double.parseDouble(a[4])));
		if (r.error != null) {
			System.out.println("ROUTE FAILED: " + r.error);
			System.exit(1);
		}
		System.out.printf("route: %.1f km, %.0f min, %d points, calculated in %.1f s%n",
				r.meters / 1000, r.seconds / 60, r.points31.size(), r.calcMillis / 1000.0);
		if (r.meters < 1000 || r.points31.size() < 10) {
			System.out.println("ROUTE TOO SHORT");
			System.exit(1);
		}
	}
}
