package io.github.atb00ker.stargazer;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GuideReading {
    private static final Pattern REFERENCE = Pattern.compile(
            "(?:wiki\\.)?creativecommons\\.org(?:/[a-zA-Z_]+)?");

    static final class Story {
        final String recording;
        final String positionKey;
        final String title;
        final String body;
        final boolean chapter;
        final String source;
        final String address;

        Story(String[] fields) {
            recording = fields[0] + "-" + fields[1];
            chapter = fields[1].equals("chapter");
            positionKey = chapter ? recording + "-" + Integer.toHexString(fields[3].hashCode()) : recording;
            title = fields[2];
            body = fields[3].replace("\\n", "\n");
            source = fields[4];
            address = fields[5];
        }

        String preview() {
            for (String part : body.split("\n\\s*\n")) {
                if (!part.startsWith("## ")) return part;
            }
            return "";
        }
    }

    static Map<String, List<Story>> stories(MainActivity activity) {
        Map<String, List<Story>> entries = new LinkedHashMap<>();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                activity.getAssets().open("stories.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = input.readLine()) != null;) {
                String[] fields = line.split("\t", -1);
                if (fields.length == 6) entries.computeIfAbsent(fields[0], key -> new ArrayList<>()).add(new Story(fields));
            }
        } catch (IOException ignored) {
            // The observing entry stays available if the optional readings cannot be opened.
        }
        return entries;
    }

    static void external(MainActivity activity, String address) {
        Uri uri = Uri.parse(address);
        if (!"https".equals(uri.getScheme())) return;
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException error) {
            ScrollView scroll = new ScrollView(activity);
            TextView message = activity.text("Select and copy the address to open it on another device.\n\n"
                    + address, 16);
            message.setTextIsSelectable(true);
            message.setLineSpacing(activity.dp(4), 1);
            scroll.addView(message);
            Ui.sheet(activity, "No Browser Available", scroll).show();
        }
    }

    // Keep legal paragraph and clause boundaries while removing print-width wrapping.
    static String[] licenseParagraphs(String source) {
        return source.replace("CC-\n     licensed", "CC-licensed")
                .replaceAll("(?m)^=+$", "").trim().split("\n\\s*\n");
    }

    static CharSequence licenseText(MainActivity activity, String paragraph) {
        String body = paragraph.trim().replaceAll("\\s+", " ");
        Matcher references = REFERENCE.matcher(body);
        if (!references.find()) return body;
        SpannableStringBuilder result = new SpannableStringBuilder();
        int cursor = 0;
        do {
            result.append(body, cursor, references.start());
            String address = references.group();
            String label;
            if (address.endsWith("_licensors")) label = "Guidance for Licensors";
            else if (address.endsWith("_licensees")) label = "Guidance for Licensees";
            else if (address.endsWith("/compatiblelicenses")) label = "Compatible Licenses";
            else if (address.endsWith("/policies")) label = "Creative Commons Policies";
            else label = "Creative Commons";
            int start = result.length();
            result.append(label).append(" ↗");
            result.setSpan(new ClickableSpan() {
                @Override public void onClick(View view) {
                    external(activity, "https://" + address);
                }
            }, start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            cursor = references.end();
        } while (references.find());
        return result.append(body, cursor, body.length());
    }
}
