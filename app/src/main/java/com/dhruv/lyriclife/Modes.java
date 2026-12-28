package com.dhruv.lyriclife;

/** The layouts, in the order they are offered, with one plain line about each. */
final class Modes {
    /** The order version 11 stored as an index. Only used to read old settings. */
    static final String[] OLD_ORDER = {"auto", "drift", "angle", "scatter", "poster", "depth", "impact", "slice", "glitch",
            "echo", "cinema", "whip", "message", "graph", "solo", "auto2", "auto1"};

    /** {id, name, description} */
    static final String[][] MAIN = {
            {"auto", "Director", "Chooses a layout for every line"},
            {"sing", "Sing", "Whole lines to read and sing along to"},
            {"editorial", "Editorial", "A printed page: one line set large, its neighbours small"},
            {"poster", "Poster", "Big rows, one word on a bar of colour"},
            {"impact", "Impact", "Heavy caps that fill the screen"},
            {"cinema", "Cinema", "Quiet serif type, slow focus"},
            {"solo", "Solo", "One word at a time"},
            {"drift", "Drift", "Tilted words joined by a curve"},
            {"scatter", "Scatter", "A loose collage of words"},
            {"depth", "Depth", "Words at different distances"},
            {"stairs", "Stairs", "Each phrase one step further"},
            {"wave", "Wave", "Rows that ride a swell"},
            {"spine", "Spine", "One word upright, the rest beside it"},
            {"message", "Chat", "The song as a conversation"},
            {"graph", "Vine", "One long line the camera follows"},
    };

    /** Kept for people who use them; new entrances and the layouts above cover the same ground. */
    static final String[][] ARCHIVE = {
            {"angle", "Angle", "Rows at different tilts"},
            {"slice", "Slice", "Words cut in two"},
            {"whip", "Whip", "The page whips in sideways"},
            {"glitch", "Glitch", "Strips, split colour, scramble"},
            {"echo", "Echo", "Outlined repeats"},
            {"auto2", "Auto 2.0", "The mix from version 2"},
            {"auto1", "Auto 1.0", "The mix from version 1"},
    };

    static String name(String id) {
        for (String[] m : MAIN) if (m[0].equals(id)) return m[1];
        for (String[] m : ARCHIVE) if (m[0].equals(id)) return m[1];
        return id;
    }

    static boolean archived(String id) {
        for (String[] m : ARCHIVE) if (m[0].equals(id)) return true;
        return false;
    }

    private Modes() {
    }
}
