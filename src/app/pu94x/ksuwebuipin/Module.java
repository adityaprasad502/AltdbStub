package app.pu94x.ksuwebuipin;

import android.graphics.Bitmap;

/** An installed module that ships a WebUI. */
final class Module {
    final String id;
    final String name;
    final String version;
    final String description;
    final Bitmap icon;

    Module(String id, String name, String version, String description, Bitmap icon) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.description = description;
        this.icon = icon;
    }
}
