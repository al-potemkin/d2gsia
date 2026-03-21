package com.d2gsia.app.desktop.util;

import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Minimal Valve KeyValues (VDF) parser and writer.
 * <p>
 * Supports the subset used by Steam config files:
 * <pre>
 *   "key" "value"
 *   "key"
 *   {
 *       "nested" "value"
 *   }
 * </pre>
 * Preserves original whitespace/indentation on write by re-serialising the
 * parsed tree with consistent tab-based indentation.
 */
@Slf4j
public class VdfDocument {

    // ─── Root ─────────────────────────────────────────────────────────

    private final List<VdfNode> roots = new ArrayList<>();

    public List<VdfNode> roots() {
        return roots;
    }

    /**
     * First root node whose key matches (case-insensitive).
     */
    public Optional<VdfNode> root(String key) {
        return roots.stream()
                .filter(node -> node.key.equalsIgnoreCase(key))
                .findFirst();
    }

    // ─── Parse ────────────────────────────────────────────────────────

    public static VdfDocument parse(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        return parse(text);
    }

    public static VdfDocument parse(String text) {
        VdfDocument doc = new VdfDocument();
        Tokenizer tokens = new Tokenizer(text);
        while (tokens.hasMore()) {
            VdfNode node = parseNode(tokens);
            if (node != null) {
                doc.roots.add(node);
            }
        }
        return doc;
    }

    private static VdfNode parseNode(Tokenizer tokenizer) {
        String key = tokenizer.nextToken();
        if (key == null) {
            return null;
        }

        String peek = tokenizer.peekToken();
        if ("{".equals(peek)) {
            tokenizer.nextToken(); // consume "{"
            VdfNode node = new VdfNode(key);
            while (true) {
                String peekToken = tokenizer.peekToken();
                if (peekToken == null || "}".equals(peekToken)) {
                    tokenizer.nextToken();
                    break;
                }

                VdfNode child = parseNode(tokenizer);
                if (child != null) {
                    node.children.add(child);
                }
            }
            return node;
        } else {
            String value = tokenizer.nextToken();
            return new VdfNode(key, value != null ? value : Strings.EMPTY);
        }
    }

    // ─── Write ────────────────────────────────────────────────────────

    public void write(Path path) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (VdfNode node : roots) {
            writeNode(sb, node, 0);
        }
        Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
    }

    private void writeNode(StringBuilder sb, VdfNode node, int depth) {
        String indent = "\t".repeat(depth);
        sb.append(indent).append('"').append(escape(node.key)).append('"');
        if (node.isLeaf()) {
            sb.append("\t\t\"").append(escape(node.value)).append("\"\n");
        } else {
            sb.append('\n').append(indent).append("{\n");
            for (VdfNode c : node.children) writeNode(sb, c, depth + 1);
            sb.append(indent).append("}\n");
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────

    private static String escape(String s) {
        return s == null
                ? Strings.EMPTY
                : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    // ─── Node ─────────────────────────────────────────────────────────

    public static class VdfNode {
        public final String key;
        public String value;            // non-null → leaf
        public List<VdfNode> children;  // non-null → object

        private VdfNode(String key, String value) {
            this.key = key;
            this.value = value;
        }

        private VdfNode(String key) {
            this.key = key;
            this.children = new ArrayList<>();
        }

        public boolean isObject() {
            return children != null;
        }

        public boolean isLeaf() {
            return value != null;
        }

        /**
         * Case-insensitive child lookup.
         */
        public Optional<VdfNode> child(String key) {
            if (children != null) {
                return children.stream()
                        .filter(c -> c.key.equalsIgnoreCase(key))
                        .findFirst();
            }
            return Optional.empty();

        }

        /**
         * Get or create an object child with the given key.
         */
        public VdfNode objectOrCreate(String key) {
            return child(key).orElseGet(() -> {
                VdfNode node = new VdfNode(key);
                children.add(node);
                return node;
            });
        }

        /**
         * Set a leaf value, creating the node if absent.
         */
        public void setLeaf(String key, String leafValue) {
            Optional<VdfNode> existing = child(key);
            if (existing.isPresent()) {
                existing.get().value = leafValue;
            } else {
                children.add(new VdfNode(key, leafValue));
            }
        }

        /**
         * Return leaf value for key, or empty.
         */
        public Optional<String> leafValue(String key) {
            return child(key)
                    .filter(VdfNode::isLeaf)
                    .map(node -> node.value);
        }
    }

    // ─── Tokenizer ────────────────────────────────────────────────────

    private static class Tokenizer {
        private final String src;
        private int pos = 0;
        private String peeked;

        Tokenizer(String src) {
            this.src = src;
        }

        boolean hasMore() {
            return peekToken() != null;
        }

        String peekToken() {
            if (peeked == null) {
                peeked = readNext();
            }
            return peeked;
        }

        String nextToken() {
            if (peeked != null) {
                String token = peeked;
                peeked = null;
                return token;
            }
            return readNext();
        }

        private String readNext() {
            skipWhitespaceAndComments();
            if (pos >= src.length()) {
                return null;
            }
            char character = src.charAt(pos);
            if (character == '{' || character == '}') {
                pos++;
                return String.valueOf(character);
            }
            if (character == '"') {
                return readQuoted();
            }
            return readUnquoted();  // Unquoted token (rare in modern VDF but possible)
        }

        private String readQuoted() {
            pos++; // skip opening "
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char character = src.charAt(pos++);
                if (character == '\\' && pos < src.length()) {
                    char esc = src.charAt(pos++);
                    sb.append(esc == 'n' ? '\n' : esc == 't' ? '\t' : esc);
                } else if (character == '"') {
                    break;
                } else {
                    sb.append(character);
                }
            }
            return sb.toString();
        }

        private String readUnquoted() {
            int start = pos;
            while (pos < src.length()
                    && !Character.isWhitespace(src.charAt(pos))
                    && src.charAt(pos) != '{' && src.charAt(pos) != '}') {
                pos++;
            }
            return src.substring(start, pos);
        }

        private void skipWhitespaceAndComments() {
            while (pos < src.length()) {
                char character = src.charAt(pos);
                if (Character.isWhitespace(character)) {
                    pos++;
                    continue;
                }
                if (character == '/' && pos + 1 < src.length() && src.charAt(pos + 1) == '/') {
                    while (pos < src.length() && src.charAt(pos) != '\n') pos++;
                    continue;
                }
                break;
            }
        }
    }
}