package io.github.atb00ker.stargazer;

import static io.github.atb00ker.stargazer.MainActivity.INK;
import static io.github.atb00ker.stargazer.MainActivity.MUTED;
import static io.github.atb00ker.stargazer.MainActivity.SURFACE;
import static io.github.atb00ker.stargazer.Ui.ACCENT;
import static io.github.atb00ker.stargazer.Ui.RULE;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint("ViewConstructor") // Programmatic screen with required host and catalog.
final class GuideView extends LinearLayout {
    private final MainActivity activity;
    private final GuideNarration narration;
    private final Catalog catalog;
    private final Runnable close;
    private final FrameLayout content;
    private final TextView heading;
    private final Button contents;
    private final SharedPreferences bookmarks;
    private final ArrayDeque<Page> history = new ArrayDeque<>();
    private Page current;
    private Map<String, List<GuideReading.Story>> stories;

    private static final class Page {
        final String title;
        final View view;
        final ScrollView scroller;
        int scrollPosition;
        String chapterKey;
        List<TextView> sections = Collections.emptyList();

        Page(String title, View view) {
            this(title, view, view instanceof ScrollView ? (ScrollView) view : null);
        }

        Page(String title, View view, ScrollView scroller) {
            this.title = title;
            this.view = view;
            this.scroller = scroller;
        }
    }

    GuideView(MainActivity activity, Catalog catalog, String id, Runnable close) {
        super(activity);
        this.activity = activity;
        narration = new GuideNarration(activity);
        this.catalog = catalog;
        this.close = close;
        bookmarks = activity.getSharedPreferences("chapter_positions", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        setBackgroundColor(INK);
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(activity.dp(20), activity.dp(12), activity.dp(20), activity.dp(12));
        bar.addView(Ui.iconButton(activity, "back", "Back", this::back));
        heading = activity.text("Field Guide", 24);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        heading.setPadding(activity.dp(14), 0, activity.dp(8), 0);
        bar.addView(heading, new LayoutParams(0, -2, 1));
        contents = Ui.iconButton(activity, "contents", "Contents", this::showContents);
        contents.setVisibility(View.GONE);
        bar.addView(contents, new LayoutParams(-2, -2));
        addView(bar, new LayoutParams(-1, -2));
        content = new FrameLayout(activity);
        addView(content, new LayoutParams(-1, 0, 1));
        if (id == null) browse();
        else openEntry(id);
    }

    void pauseNarration() {
        narration.pause();
        if (current == null || current.chapterKey == null || !current.scroller.isLaidOut()) return;
        int position = current.scroller.getScrollY();
        if (bookmarks.getInt(current.chapterKey, -1) != position) {
            bookmarks.edit().putInt(current.chapterKey, position).apply();
        }
    }

    private void showContents() {
        Page page = current;
        if (page == null || page.sections.isEmpty()) return;
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(rows);
        Dialog sheet = Ui.sheet(activity, "Contents", scroll);
        int selected = 0;
        for (int index = 0; index < page.sections.size(); index++) {
            TextView section = page.sections.get(index);
            if (section.getTop() <= page.scroller.getScrollY() + activity.dp(20)) selected = index;
            Button target = activity.button(section.getText().toString(), () -> {
                sheet.dismiss();
                if (current != page) return;
                page.scroller.scrollTo(0, section.getTop());
                section.announceForAccessibility(section.getText());
            });
            target.setTextSize(16);
            target.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            target.setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(10));
            LayoutParams item = new LayoutParams(-1, -2);
            item.topMargin = activity.dp(6);
            rows.addView(target, item);
        }
        Button currentSection = (Button) rows.getChildAt(selected);
        currentSection.setSelected(true);
        currentSection.setTextColor(ACCENT);
        Ui.leading(currentSection, "book");
        sheet.show();
        scroll.post(() -> scroll.scrollTo(0, Math.max(0, currentSection.getTop() - scroll.getHeight() / 2)));
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        int edge = Math.max(0, (width - activity.dp(720)) / 2);
        setPadding(edge, 0, edge, 0);
    }

    @Override protected void onDetachedFromWindow() {
        pauseNarration();
        super.onDetachedFromWindow();
    }

    void back() {
        pauseNarration();
        hideKeyboard();
        if (history.isEmpty()) close.run();
        else show(history.removeLast(), false);
    }

    private void hideKeyboard() {
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
    }

    private void show(Page page, boolean remember) {
        pauseNarration();
        if (remember && current != null) {
            if (current.scroller != null) current.scrollPosition = current.scroller.getScrollY();
            if (history.size() == 24) history.removeFirst();
            history.addLast(current);
        }
        content.removeAllViews();
        current = page;
        heading.setText(page.title);
        contents.setVisibility(page.sections.isEmpty() ? View.GONE : View.VISIBLE);
        content.addView(page.view, new FrameLayout.LayoutParams(-1, -1));
        if (page.scroller != null) page.scroller.post(() -> {
            if (current == page) page.scroller.scrollTo(0, page.scrollPosition);
        });
        announceForAccessibility(page.title);
    }

    private GradientDrawable surface(int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(SURFACE);
        shape.setCornerRadius(activity.dp(radius));
        return shape;
    }

    private void browse() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(VERTICAL);
        column.setPadding(activity.dp(20), 0, activity.dp(20), 0);
        column.setFocusableInTouchMode(true);

        EditText search = new EditText(activity);
        search.setHint("Find a constellation or star");
        search.setSingleLine();
        Ui.input(search);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        Ui.leading(search, "search");
        LinearLayout searchRow = new LinearLayout(activity);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.addView(search, new LayoutParams(0, -2, 1));
        Button clear = Ui.iconButton(activity, "close", "Clear Search", () -> search.setText(""));
        LayoutParams clearParams = new LayoutParams(-2, -2);
        clearParams.setMarginStart(activity.dp(6));
        clear.setVisibility(GONE);
        searchRow.addView(clear, clearParams);
        column.addView(searchRow, new LayoutParams(-1, -2));

        TextView summary = activity.text("", 14);
        summary.setTextColor(MUTED);
        summary.setPadding(0, activity.dp(16), 0, activity.dp(6));
        summary.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        column.addView(summary, new LayoutParams(-1, -2));
        TextView empty = activity.text("Try another name, abbreviation or HIP number.", 16);
        empty.setGravity(Gravity.CENTER);
        empty.setTextColor(MUTED);
        empty.setVisibility(GONE);
        column.addView(empty, new LayoutParams(-1, 0, 1));
        ListView list = new ListView(activity);
        list.setEmptyView(empty);
        list.setDivider(new ColorDrawable(RULE));
        list.setDividerHeight(Math.max(1, activity.dp(1)));
        list.setVerticalScrollBarEnabled(false);
        column.addView(list, new LayoutParams(-1, 0, 1));
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(VERTICAL);
        footer.setPadding(0, activity.dp(12), 0, activity.dp(12));
        resource(footer, "Observing Tips", this::tips);
        resource(footer, "About Stargazer", this::about);
        list.addFooterView(footer, null, false);

        ArrayAdapter<String> labels = new ArrayAdapter<String>(activity, 0) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                ResultRow row = recycled == null ? new ResultRow() : (ResultRow) recycled;
                row.bind(getItem(position));
                return row;
            }
        };
        list.setAdapter(labels);
        list.setOnItemClickListener((parent, row, position, rowId) -> {
            hideKeyboard();
            if (position < labels.getCount()) openEntry(labels.getItem(position));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                boolean browse = value.toString().trim().isEmpty();
                clear.setVisibility(browse ? GONE : VISIBLE);
                if (browse && list.getFooterViewsCount() == 0) list.addFooterView(footer, null, false);
                if (!browse && list.getFooterViewsCount() > 0) list.removeFooterView(footer);
                filter(value.toString(), labels, summary);
                list.setSelection(0);
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        filter("", labels, summary);
        show(new Page("Field Guide", column), false);
        column.requestFocus();
    }

    private final class ResultRow extends LinearLayout {
        private final TextView title = activity.text("", 17);
        private final TextView detail = activity.text("", 14);
        private final FrameLayout preview = new FrameLayout(activity);

        ResultRow() {
            super(activity);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(0, activity.dp(11), 0, activity.dp(11));
            preview.setBackground(surface(12));
            addView(preview, new LayoutParams(activity.dp(52), activity.dp(52)));
            LinearLayout words = new LinearLayout(activity);
            words.setOrientation(VERTICAL);
            words.setPadding(activity.dp(14), 0, activity.dp(8), 0);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            detail.setTextColor(MUTED);
            words.addView(title);
            words.addView(detail);
            addView(words, new LayoutParams(0, -2, 1));
            ImageView arrow = new ImageView(activity);
            arrow.setImageDrawable(Ui.icon(activity, "right", MUTED, 20));
            arrow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(arrow);
        }

        void bind(String id) {
            Catalog.Constellation item = catalog.constellationIndex.get(id);
            title.setText(catalog.title(id));
            preview.removeAllViews();
            if (item != null) {
                String identification = item.name + " · " + item.abbreviation;
                detail.setText(identification);
                preview.addView(new Diagram(activity, catalog, item));
            } else {
                Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
                String designation = "HIP " + star.hip;
                String pattern = catalog.constellationIndex.get(star.abbreviation).latin;
                String identification = star.name.equals(designation) ? pattern : pattern + " · " + designation;
                detail.setText(identification);
                ImageView symbol = new ImageView(activity);
                symbol.setScaleType(ImageView.ScaleType.CENTER);
                symbol.setImageDrawable(Ui.icon(activity, "star", ACCENT, 24));
                symbol.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                preview.addView(symbol);
            }
        }
    }

    private void filter(String text, ArrayAdapter<String> labels, TextView summary) {
        String query = text.trim().toLowerCase(Locale.ROOT);
        labels.setNotifyOnChange(false);
        labels.clear();
        for (Catalog.Constellation item : catalog.constellations) {
            if ((item.latin + " " + item.name + " " + item.abbreviation).toLowerCase(Locale.ROOT).contains(query)) {
                labels.add(item.abbreviation);
            }
        }
        if (!query.isEmpty()) {
            for (Catalog.Star star : catalog.stars) {
                if ((star.name + " HIP " + star.hip).toLowerCase(Locale.ROOT).contains(query)) {
                    labels.add(Integer.toString(star.hip));
                }
            }
        }
        int count = labels.getCount();
        String result = query.isEmpty() ? count + " constellations" :
                count == 0 ? "No matches" : count == 1 ? "1 match" : count + " matches";
        summary.setText(result);
        labels.notifyDataSetChanged();
    }

    private void openEntry(String id) {
        LinearLayout article = articleLayout();
        Catalog.Constellation constellation = catalog.constellationIndex.get(id);
        if (constellation != null) {
            subtitle(article, constellation.name + " · " + constellation.abbreviation);
            Diagram diagram = new Diagram(activity, catalog, constellation);
            diagram.setContentDescription("Line figure of " + constellation.latin);
            diagram.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            diagram.setBackground(surface(18));
            LayoutParams chart = new LayoutParams(-1, activity.dp(190));
            chart.bottomMargin = activity.dp(8);
            article.addView(diagram, chart);
            List<GuideReading.Story> entries = storyEntries().getOrDefault(id, Collections.emptyList());
            TextView storyJump = null;
            GuideReading.Story chapter = null;
            for (GuideReading.Story story : entries) {
                if (story.chapter) {
                    chapter = story;
                    break;
                }
            }
            if (!entries.isEmpty()) {
                String jumpLabel = chapter != null ? "Chapter and Stories ↓"
                        : getResources().getQuantityString(R.plurals.guide_story_count, entries.size(), entries.size());
                storyJump = activity.button(jumpLabel, () -> { });
                storyJump.setTextSize(16);
                storyJump.setTextColor(ACCENT);
                storyJump.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                storyJump.setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(10));
                Ui.leading(storyJump, "book");
                article.addView(storyJump, new LayoutParams(-1, -2));
            }
            paragraph(article, "Observing Notes", 21);
            for (String note : catalog.entryText(activity.getAssets(), id).split("\n\\s*\n")) {
                paragraph(article, note, 17);
            }
            if (!constellation.notable.isEmpty()) paragraph(article, "Notable Stars", 21);
            for (int hip : constellation.notable) link(article, Integer.toString(hip));
            if (!constellation.related.isEmpty()) paragraph(article, "Nearby Constellations", 21);
            for (String related : constellation.related) link(article, related);
            if (storyJump != null) {
                TextView storiesHeading = paragraph(article, "Stories", 23);
                storyJump.setOnClickListener(view -> {
                    if (article.getParent() instanceof ScrollView) {
                        ((ScrollView) article.getParent()).smoothScrollTo(0, storiesHeading.getTop());
                    }
                });
                if (chapter != null) {
                    addStoryCard(article, constellation, chapter);
                    if (entries.size() > 1) paragraph(article, "Companion Stories", 21);
                }
                for (GuideReading.Story story : entries) {
                    if (!story.chapter) addStoryCard(article, constellation, story);
                }
            }
        } else {
            Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
            String pattern = catalog.constellationIndex.get(star.abbreviation).latin;
            subtitle(article, star.name.equals("HIP " + star.hip) ? pattern : pattern + " · HIP " + star.hip);
            paragraph(article, catalog.entryText(activity.getAssets(), id), 17);
            link(article, star.abbreviation);
        }
        showArticle(catalog.title(id), article);
    }

    private Map<String, List<GuideReading.Story>> storyEntries() {
        if (stories == null) stories = GuideReading.stories(activity);
        return stories;
    }

    private void addStoryCard(LinearLayout article, Catalog.Constellation constellation, GuideReading.Story story) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(VERTICAL);
        int inset = activity.dp(15);
        card.setPadding(inset, inset, inset, inset);
        if (story.chapter) {
            TextView label = activity.text("Constellation Chapter", 14);
            label.setTextColor(MUTED);
            label.setPadding(0, 0, 0, activity.dp(5));
            card.addView(label, new LayoutParams(-1, -2));
        }
        TextView title = activity.text(story.title, story.chapter ? 22 : 19);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(title, new LayoutParams(-1, -2));
        TextView lead = activity.text(story.preview(), 15);
        lead.setMaxLines(story.chapter ? 3 : 2);
        lead.setEllipsize(TextUtils.TruncateAt.END);
        lead.setTextColor(MUTED);
        lead.setPadding(0, activity.dp(6), 0, 0);
        lead.setLineSpacing(activity.dp(3), 1);
        card.addView(lead, new LayoutParams(-1, -2));
        addArticleCard(article, card, () -> openStory(constellation, story));
    }

    private void openStory(Catalog.Constellation constellation, GuideReading.Story story) {
        LinearLayout article = articleLayout();
        TextView title = paragraph(article, story.title, 30);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        List<TextView> sections = new ArrayList<>();
        for (String section : story.body.split("\n\\s*\n")) {
            if (story.chapter && section.startsWith("## ")) {
                TextView heading = paragraph(article, section.substring(3), 22);
                heading.setTextColor(ACCENT);
                sections.add(heading);
            } else {
                TextView body = paragraph(article, section, 18);
                body.setTypeface(Typeface.SERIF);
                body.setLineSpacing(activity.dp(6), 1);
            }
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(article, new ScrollView.LayoutParams(-1, -2));
        LinearLayout reading = new LinearLayout(activity);
        reading.setOrientation(VERTICAL);
        reading.addView(scroll, new LayoutParams(-1, 0, 1));
        LayoutParams player = new LayoutParams(-1, -2);
        player.setMargins(activity.dp(16), activity.dp(8), activity.dp(16), activity.dp(12));
        reading.addView(narration.control(story.recording, story.positionKey), player);
        Page chapter = new Page(constellation.latin, reading, scroll);
        if (story.chapter) {
            chapter.chapterKey = story.positionKey;
            chapter.sections = sections;
            chapter.scrollPosition = bookmarks.getInt(story.positionKey, 0);
        }
        show(chapter, true);
    }

    private void tips() {
        LinearLayout article = articleLayout();
        TextView start = paragraph(article, "Find Your First Star", 21);
        Ui.leading(start, "compass");
        paragraph(article, "Allow camera access and set your observing location. The camera opens automatically. "
                + "Point the rear camera at the sky and turn on AR. Move away from magnets and metal, then give the compass a moment to settle.", 17);
        paragraph(article, "Start with a bright star near the middle of the screen. "
                + "Tap a ring to identify a star or a line to explore its constellation.", 17);
        TextView conditions = paragraph(article, "When Stars Are Hard to See", 21);
        Ui.leading(conditions, "star");
        paragraph(article, "The guide predicts where stars should appear. Clouds, daylight, city lights "
                + "and the camera’s sensitivity can hide stars even when the guide marks them.", 17);

        showArticle("Observing Tips", article);
    }

    private void about() {
        LinearLayout article = articleLayout();
        paragraph(article, "A pocket guide to the night sky. The charts, stories and recordings work offline.", 17);
        resource(article, "Sources and Credits", this::sources);
        resource(article, "Licenses", this::licenses);
        showArticle("About Stargazer", article);
    }

    private void licenses() {
        LinearLayout article = articleLayout();
        paragraph(article, "Application Code", 20);
        paragraph(article, "The Stargazer app code uses the MIT License.", 16);
        resource(article, "App Code License", this::codeLicense);
        paragraph(article, "Guide Content", 20);
        paragraph(article, "Adapted chart data, articles, stories and narration use Creative Commons Attribution-ShareAlike 4.0.", 16);
        resource(article, "Full Content License", this::license);
        paragraph(article, "City Coordinates", 20);
        paragraph(article, "The city data is adapted from GeoNames under Creative Commons Attribution 4.0.", 16);
        external(article, "Creative Commons Attribution 4.0", "https://creativecommons.org/licenses/by/4.0/");
        showArticle("Licenses", article);
    }

    private void sources() {
        LinearLayout article = articleLayout();
        paragraph(article, "Links marked ↗ open in your browser and may require internet access.", 16);
        String credits = Catalog.readText(activity.getAssets(), "credits.txt");
        String[] sections = credits.split("\n\n");
        for (String section : sections) {
            String[] lines = section.split("\n");
            if (lines[0].equals("Additional reading")) {
                paragraph(article, "Additional Reading", 20);
                for (int index = 1; index + 1 < lines.length; index += 2) {
                    external(article, lines[index], lines[index + 1]);
                }
            } else if (!lines[0].startsWith("Both source datasets")) {
                String label = lines[0].equals("Stars and profiles") ? "Stars and Profiles" :
                        lines[0].equals("Observing notes") ? "Observing Notes" : lines[0];
                paragraph(article, label, 20);
                for (int index = 1; index < lines.length; index++) {
                    if (lines[index].startsWith("https://")) {
                        external(article, lines[index].contains("astronexus") ?
                                "HYG Star Database" : "Stellarium Modern Sky Culture", lines[index]);
                    } else paragraph(article, lines[index], 16);
                }
            }
        }
        paragraph(article, "City Coordinates", 20);
        paragraph(article, CitySearch.CREDITS.replace(" (geonames.org)", "")
                .replace(" (creativecommons.org/licenses/by/4.0/)", ""), 16);
        external(article, "GeoNames", "https://www.geonames.org/");
        external(article, "Creative Commons Attribution 4.0", "https://creativecommons.org/licenses/by/4.0/");
        paragraph(article, "Stories and Narration", 20);
        paragraph(article, "Stargazer retells the traditions and histories described in the references. "
                + "English narration uses Piper and Bryce Beattie’s LJ Speech voice, trained on public domain recordings.", 16);
        resource(article, "Story References", this::storyReferences);
        external(article, "Piper LJ Speech Voice",
                "https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_US/ljspeech/medium");
        showArticle("Sources and Credits", article);
    }

    private void storyReferences() {
        LinearLayout article = articleLayout();
        for (Catalog.Constellation constellation : catalog.constellations) {
            List<GuideReading.Story> entries = storyEntries().get(constellation.abbreviation);
            if (entries == null || entries.isEmpty()) continue;
            paragraph(article, constellation.latin, 20);
            for (GuideReading.Story story : entries) {
                paragraph(article, story.title, 16);
                external(article, story.source, story.address);
            }
        }
        showArticle("Story References", article);
    }

    private Button resource(LinearLayout article, String label, Runnable action) {
        Button link = activity.button(label, action);
        link.setTextColor(ACCENT);
        link.setTextSize(16);
        link.setCompoundDrawablePadding(activity.dp(10));
        link.setCompoundDrawablesRelative(null, null, Ui.icon(activity, "right", ACCENT, 20), null);
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setPadding(activity.dp(14), activity.dp(8), activity.dp(14), activity.dp(8));
        LayoutParams params = new LayoutParams(-1, -2);
        params.bottomMargin = activity.dp(6);
        article.addView(link, params);
        return link;
    }

    private void external(LinearLayout article, String label, String address) {
        Button link = resource(article, label, () -> GuideReading.external(activity, address));
        link.setContentDescription(label + ", opens in browser");
        link.setCompoundDrawablesRelative(null, null, Ui.icon(activity, "external", ACCENT, 20), null);
    }

    private void license() {
        LinearLayout article = articleLayout();
        String source = Catalog.readText(activity.getAssets(), "CC-BY-SA-4.0.txt");
        for (String clause : GuideReading.licenseParagraphs(source)) {
            boolean heading = clause.startsWith("Section ") || clause.startsWith("Attribution-ShareAlike")
                    || clause.startsWith("Using Creative Commons Public Licenses")
                    || clause.startsWith("Creative Commons Attribution-ShareAlike");
            TextView part = paragraph(article, GuideReading.licenseText(activity, clause), heading ? 20 : 16);
            int indentation = 0;
            while (indentation < clause.length() && clause.charAt(indentation) == ' ') indentation++;
            part.setPadding(activity.dp(Math.min(3, indentation / 5) * 8),
                    part.getPaddingTop(), 0, part.getPaddingBottom());
        }
        showArticle("Full License", article);
    }

    private void codeLicense() {
        LinearLayout article = articleLayout();
        String source = Catalog.readText(activity.getAssets(), "MIT.txt");
        for (String clause : GuideReading.licenseParagraphs(source)) {
            paragraph(article, clause.trim(), clause.equals("MIT License") ? 20 : 16);
        }
        showArticle("App Code License", article);
    }

    private void link(LinearLayout article, String id) {
        ResultRow row = new ResultRow();
        row.bind(id);
        if (!catalog.constellationIndex.containsKey(id)) {
            Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
            String magnitude = String.format(Locale.getDefault(), "Apparent Magnitude %.1f", star.magnitude);
            row.detail.setText(star.name.equals("HIP " + star.hip) ? magnitude : "HIP " + star.hip + " · " + magnitude);
        }
        row.preview.setBackground(activity.panel(INK, 12));
        row.setPadding(activity.dp(10), activity.dp(9), activity.dp(12), activity.dp(9));
        addArticleCard(article, row, () -> openEntry(id));
    }

    private void addArticleCard(LinearLayout article, View card, Runnable action) {
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x447e8ba0), surface(14), null));
        card.setFocusable(true);
        card.setOnClickListener(view -> action.run());
        LayoutParams params = new LayoutParams(-1, -2);
        params.bottomMargin = activity.dp(9);
        article.addView(card, params);
    }

    private void showArticle(String title, LinearLayout article) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(article, new ScrollView.LayoutParams(-1, -2));
        show(new Page(title, scroll), true);
    }

    private LinearLayout articleLayout() {
        LinearLayout article = new LinearLayout(activity);
        article.setOrientation(VERTICAL);
        article.setPadding(activity.dp(20), 0, activity.dp(20), activity.dp(28));
        return article;
    }

    private void subtitle(LinearLayout article, String value) {
        TextView text = activity.text(value, 16);
        text.setTextColor(ACCENT);
        text.setPadding(0, 0, 0, activity.dp(14));
        article.addView(text, new LayoutParams(-1, -2));
    }

    private TextView paragraph(LinearLayout article, CharSequence value, int size) {
        TextView text = activity.text("", size);
        text.setText(value);
        if (value instanceof Spanned) {
            text.setLinkTextColor(ACCENT);
            text.setMovementMethod(LinkMovementMethod.getInstance());
        }
        text.setLineSpacing(activity.dp(4), 1);
        if (size >= 20) {
            text.setTypeface(Typeface.DEFAULT_BOLD);
            if (android.os.Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
        }
        text.setPadding(0, activity.dp(size >= 20 ? 18 : 8), 0, activity.dp(8));
        article.addView(text, new LayoutParams(-1, -2));
        return text;
    }

    private static final class Diagram extends View {
        private final Catalog.Constellation constellation;
        private final Map<Integer, double[]> points = new LinkedHashMap<>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double left = Double.POSITIVE_INFINITY;
        private double right = Double.NEGATIVE_INFINITY;
        private double bottom = Double.POSITIVE_INFINITY;
        private double top = Double.NEGATIVE_INFINITY;

        Diagram(Context context, Catalog catalog, Catalog.Constellation constellation) {
            super(context);
            this.constellation = constellation;
            Map<Integer, Catalog.Star> members = new LinkedHashMap<>();
            for (Catalog.Edge edge : constellation.edges) {
                members.put(edge.first, catalog.starIndex.get(edge.first));
                members.put(edge.second, catalog.starIndex.get(edge.second));
            }
            double sumX = 0;
            double sumY = 0;
            double sumZ = 0;
            for (Catalog.Star star : members.values()) {
                double ra = Math.toRadians(star.ra);
                double dec = Math.toRadians(star.dec);
                sumX += Math.cos(dec) * Math.cos(ra);
                sumY += Math.cos(dec) * Math.sin(ra);
                sumZ += Math.sin(dec);
            }
            double raCenter = Math.atan2(sumY, sumX);
            double decCenter = Math.atan2(sumZ, Math.hypot(sumX, sumY));
            for (Catalog.Star star : members.values()) {
                double dec = Math.toRadians(star.dec);
                double delta = Math.toRadians(star.ra) - raCenter;
                double x = -Math.cos(dec) * Math.sin(delta);
                double y = Math.sin(dec) * Math.cos(decCenter) - Math.cos(dec) * Math.cos(delta) * Math.sin(decCenter);
                points.put(star.hip, new double[]{x, y});
                left = Math.min(left, x);
                right = Math.max(right, x);
                bottom = Math.min(bottom, y);
                top = Math.max(top, y);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (points.isEmpty()) return;
            float density = getResources().getDisplayMetrics().density;
            boolean compact = getHeight() < 80 * density;
            double margin = (compact ? 8 : 24) * density;
            double scale = Math.max(0, Math.min((getWidth() - margin * 2) / Math.max(0.01, right - left),
                    (getHeight() - margin * 2) / Math.max(0.01, top - bottom)));
            double offsetX = getWidth() / 2.0 - scale * (left + right) / 2;
            double offsetY = getHeight() / 2.0 + scale * (top + bottom) / 2;
            paint.setColor(0xff90a9cc);
            paint.setStrokeWidth(density);
            for (Catalog.Edge edge : constellation.edges) {
                double[] first = points.get(edge.first);
                double[] second = points.get(edge.second);
                canvas.drawLine((float) (offsetX + scale * first[0]), (float) (offsetY - scale * first[1]),
                        (float) (offsetX + scale * second[0]), (float) (offsetY - scale * second[1]), paint);
            }
            paint.setColor(ACCENT);
            for (double[] position : points.values()) {
                canvas.drawCircle((float) (offsetX + scale * position[0]),
                        (float) (offsetY - scale * position[1]), (compact ? 1.6f : 3f) * density, paint);
            }
        }
    }
}
