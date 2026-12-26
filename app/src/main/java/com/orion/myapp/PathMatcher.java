package com.orion.myapp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Aho-Corasick: busca todas las reglas de ruta recorriendo la dirección una sola vez. */
final class PathMatcher {
    private static final class Node {
        final Map<Character, Node> next = new HashMap<>(2);
        Node fail;
        boolean end;
    }

    private final Node root = new Node();
    final int size;

    PathMatcher(Collection<String> patterns) {
        for (String p : patterns) {
            if (p.isEmpty()) continue;
            Node n = root;
            for (int i = 0; i < p.length(); i++) {
                Node child = n.next.get(p.charAt(i));
                if (child == null) {
                    child = new Node();
                    n.next.put(p.charAt(i), child);
                }
                n = child;
            }
            n.end = true;
        }
        size = patterns.size();
        ArrayDeque<Node> queue = new ArrayDeque<>();
        root.fail = root;
        queue.add(root);
        while (!queue.isEmpty()) {
            Node n = queue.poll();
            for (Map.Entry<Character, Node> e : n.next.entrySet()) {
                Node child = e.getValue();
                Node f = n.fail;
                while (f != root && !f.next.containsKey(e.getKey())) f = f.fail;
                Node target = f.next.get(e.getKey());
                child.fail = target != null && target != child ? target : root;
                child.end |= child.fail.end;
                queue.add(child);
            }
        }
    }

    boolean matches(String text) {
        Node n = root;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            Node child = n.next.get(c);
            while (child == null && n != root) {
                n = n.fail;
                child = n.next.get(c);
            }
            if (child != null) n = child;
            if (n.end) return true;
        }
        return false;
    }
}
