package io.github.atb00ker.stargazer;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GuideReading {
    private static final Pattern REFERENCE = Pattern.compile(
            "(?:wiki\\.)?creativecommons\\.org(?:/[a-zA-Z_]+)?");

    static final class Story {
        final String title;
        final String body;

        Story(String[] fields) {
            title = fields[1];
            body = fields[2].replace("\\n", "\n");
        }
    }

    static Story story(MainActivity activity, String id) {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                activity.getAssets().open("stories.tsv"), StandardCharsets.UTF_8))) {
            String prefix = id + '\t';
            for (String line; (line = input.readLine()) != null;) {
                if (line.startsWith(prefix)) {
                    String[] fields = line.split("\t", -1);
                    if (fields.length == 4) return new Story(fields);
                }
            }
        } catch (IOException ignored) {
            // The observing entry stays available if its optional reading fails.
        }
        return null;
    }

    static void external(MainActivity activity, String address) {
        Uri uri = Uri.parse(address);
        if (!"https".equals(uri.getScheme())) return;
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(activity, "No browser available for this link.", Toast.LENGTH_SHORT).show();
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
