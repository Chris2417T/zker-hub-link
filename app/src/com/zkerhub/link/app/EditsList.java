package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/**
 * The owner's corrections, grouped by road and folded away until opened (DECISIONS S66). Each edit shows the map limit and
 * the owner's, can be nudged up or down by one step, removed, or found on the map. An edit whose ways are gone from the map
 * (after a data update) says "road changed" and offers a search by its road name instead of the map. A list view recycles its
 * rows, so 2000 edits cost a screenful of views, and an open or closed group keeps the scroll position.
 */
final class EditsList {
    /** What the list asks of its owner. */
    interface Host {
        /** An edit was nudged or removed. */
        void changed();

        /** Show an edit on the map. */
        void showOnMap(EditStore.Edit e);

        /** Search the map for a road name: the ways of an edit are gone. */
        void searchFor(String road);
    }

    /** The empty tab: the old sentence, then how an edit gets here. */
    static final String EMPTY = "No corrections yet. Tap a road on the map and choose its limit.\nSave it, and it is listed here by road.";

    private static final int GROUP = 0;
    private static final int EDIT = 1;

    private static final class Item {
        final String road;
        final int count;
        final EditStore.Edit edit;

        Item(String road, int count, EditStore.Edit edit) {
            this.road = road;
            this.count = count;
            this.edit = edit;
        }
    }

    private final Context context;
    private final Corrections corrections;
    private final Host host;
    private final ListView list;
    private final LinearLayout view;
    private final TextView empty;
    private final Set<String> open = new HashSet<>();
    private final List<Item> items = new ArrayList<>();
    private final BaseAdapter adapter = new BaseAdapter() {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).edit == null ? GROUP : EDIT;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Item item = items.get(position);
            return item.edit == null ? groupRow(item, convert) : editRow(item.edit, convert);
        }
    };

    EditsList(Context context, Corrections corrections, Host host) {
        this.context = context;
        this.corrections = corrections;
        this.host = host;
        view = Ui.column(context);
        empty = Ui.text(context, EMPTY, false, true);
        empty.setGravity(Theme.GRAVITY_CENTER);
        view.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(context);
        list.setDivider(null);
        list.setAdapter(adapter);
        view.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        refresh();
    }

    View view() {
        return view;
    }

    private static String groupName(EditStore.Edit e) {
        return e.road.isEmpty() ? "Unnamed roads" : e.road;
    }

    /** Builds the rows again from the store. The scroll position stays. */
    void refresh() {
        TreeMap<String, List<EditStore.Edit>> groups = new TreeMap<>();
        for (EditStore.Edit e : corrections.edits().all()) {
            String key = groupName(e);
            List<EditStore.Edit> g = groups.get(key.toLowerCase(Locale.ROOT) + "\n" + key);
            if (g == null) {
                g = new ArrayList<>();
                groups.put(key.toLowerCase(Locale.ROOT) + "\n" + key, g);
            }
            g.add(e);
        }
        items.clear();
        for (List<EditStore.Edit> g : groups.values()) {
            String name = groupName(g.get(0));
            items.add(new Item(name, g.size(), null));
            if (open.contains(name)) {
                for (EditStore.Edit e : g) {
                    items.add(new Item(name, g.size(), e));
                }
            }
        }
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        ((View) list).setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private View groupRow(final Item item, View convert) {
        LinearLayout box;
        TextView b;
        if (convert instanceof LinearLayout && convert.getTag() instanceof TextView) {
            box = (LinearLayout) convert;
            b = (TextView) box.getTag();
        } else {
            box = Ui.column(context);
            int pad = Ui.dp(context, Theme.TARGET_GAP_DP);
            box.setPadding(pad, pad, pad, 0);
            b = Ui.button(context, "", false, null);
            box.addView(b, new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
            box.setTag(b);
        }
        b.setText(Ui.label((open.contains(item.road) ? "▾ " : "▸ ") + item.road + " (" + item.count + ")"));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!open.remove(item.road)) {
                    open.add(item.road);
                }
                refresh();
            }
        });
        return box;
    }

    private static final class Row {
        TextView text;
        TextView less;
        TextView more;
        TextView where;
        TextView remove;
    }

    private View editRow(final EditStore.Edit e, View convert) {
        Row row;
        LinearLayout box;
        if (convert instanceof LinearLayout && convert.getTag() instanceof Row) {
            box = (LinearLayout) convert;
            row = (Row) box.getTag();
        } else {
            box = Ui.column(context);
            int pad = Ui.dp(context, Theme.TARGET_GAP_DP);
            box.setPadding(pad, pad, pad, pad);
            row = new Row();
            row.text = Ui.text(context, "", false, false);
            box.addView(row.text);
            LinearLayout buttons = Ui.row(context);
            row.less = Ui.button(context, "−", false, null);
            row.more = Ui.button(context, "+", false, null);
            row.where = Ui.button(context, "", false, null);
            row.remove = Ui.button(context, "Remove", false, null);
            buttons.addView(row.less, Ui.weighted(context, 1, false));
            buttons.addView(row.more, Ui.weighted(context, 1, true));
            buttons.addView(row.where, Ui.weighted(context, 1, true));
            buttons.addView(row.remove, Ui.weighted(context, 1, true));
            box.addView(buttons, Ui.below(context, -1));
            box.setTag(row);
        }
        final int status = Corrections.status(corrections.map(), e);
        int was = Corrections.shown(e.original);
        String note = status == Corrections.INTACT ? "" : status == Corrections.GONE ? " · road changed" : " · road partly changed";
        row.text.setText(Ui.label(was + " → " + e.limit + " km/h · " + Corrections.dateText(e.changed) + note));
        row.less.setOnClickListener(nudge(e, -1));
        row.more.setOnClickListener(nudge(e, 1));
        row.where.setText(status == Corrections.GONE ? "Find road" : "Map");
        row.where.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (status == Corrections.GONE) {
                    host.searchFor(e.road);
                } else {
                    host.showOnMap(e);
                }
            }
        });
        row.remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (corrections.edits().remove(e)) {
                    host.changed();
                }
            }
        });
        return box;
    }

    private View.OnClickListener nudge(final EditStore.Edit e, final int direction) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int next = EditStore.step(e.limit, direction);
                if (next == e.limit) {
                    return;
                }
                // A save that failed is still a change in memory: the host shows the failure in its notice
                int code = corrections.edits().setLimit(e, next);
                if (code == EditStore.OK || code == EditStore.SAVE_FAILED) {
                    host.changed();
                }
            }
        };
    }
}
