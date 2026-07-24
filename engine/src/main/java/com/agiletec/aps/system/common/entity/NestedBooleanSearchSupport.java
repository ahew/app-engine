/*
 * Copyright 2015-Present Entando Inc. (http://www.entando.com) All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either version 2.1 of the License, or (at your option)
 * any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 */
package com.agiletec.aps.system.common.entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.entando.entando.ent.exception.EntRuntimeException;
import org.entando.entando.ent.util.EntLogging.EntLogFactory;
import org.entando.entando.ent.util.EntLogging.EntLogger;

import com.agiletec.aps.system.common.entity.model.IApsEntity;
import com.agiletec.aps.system.common.entity.model.attribute.AbstractComplexAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.AttributeInterface;
import com.agiletec.aps.system.common.entity.model.attribute.BooleanAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.CompositeAttribute;

/**
 * Single source of truth for indexing/searching boolean attributes nested inside a Composite
 * attribute in the DB search tables ({@code contentsearch} / {@code workcontentsearch}).
 *
 * <p>A boolean nested in a Composite is indexed under the path key {@code <composite>_<boolean>}
 * (composite names joined by '_') to avoid name collisions. All boolean-like attributes are eligible -
 * {@link BooleanAttribute} and its subclasses {@code CheckBoxAttribute} and {@code ThreeStateAttribute} -
 * governed by the {@code searchable} flag inherited from the content type. Only <b>Composite</b>
 * ancestry is supported: a boolean reached through a {@code MonoListAttribute}/{@code ListAttribute} is
 * not path-indexed.</p>
 *
 * <p>The write side ({@code AbstractEntityDAO.addEntitySearchRecord}) and the filter-key resolution
 * ({@code EntitySearchFilter.getInstance}) share this class so that the key produced by the writer is
 * exactly the key the reader resolves. It also gates {@code CompositeAttribute}'s decision to preserve
 * the {@code searchable} flag on a composite child.</p>
 *
 * @author Entando
 */
public final class NestedBooleanSearchSupport {

    private static final EntLogger logger = EntLogFactory.getSanitizedLogger(NestedBooleanSearchSupport.class);

    /** Separator used to render a nested attribute's hierarchy for humans (never occurs in a name). */
    public static final String LABEL_SEPARATOR = " > ";

    private NestedBooleanSearchSupport() {
        // utility class
    }

    /**
     * Visitor invoked once per attribute a search form should offer. {@code keyPath} is the machine
     * key (segment names joined by '_' - the DB {@code attrname} / Solr field / form field key);
     * {@code labelPath} is the human hierarchy (segment names joined by {@link #LABEL_SEPARATOR}) built
     * from the <b>real</b> tree boundaries, so it is correct even when a name itself contains '_'.
     */
    @FunctionalInterface
    private interface SearchableVisitor {
        void visit(AttributeInterface attribute, String keyPath, String labelPath, boolean topLevel);
    }

    /**
     * Whether the given attribute is a boolean-like attribute eligible for nested (path-based) DB
     * indexing, i.e. a {@link BooleanAttribute} or one of its subclasses (CheckBox, ThreeState).
     * @param attribute the attribute to test.
     * @return true if the attribute is boolean-like.
     */
    public static boolean isIndexableNestedBoolean(AttributeInterface attribute) {
        return attribute instanceof BooleanAttribute;
    }

    /**
     * Resolve a Composite-nested boolean attribute from its path key {@code <composite>_<boolean>}.
     * The traversal descends <b>only</b> through Composite children (never lists) and builds the same
     * path the writer uses, so resolution matches indexing exactly.
     * @param entity the entity (or type prototype) to inspect.
     * @param key the underscore path key.
     * @return the matching nested plain boolean attribute, or null if none matches.
     */
    public static AttributeInterface resolveNestedBooleanByKey(IApsEntity entity, String key) {
        if (null == entity || null == key) {
            return null;
        }
        return resolve(entity.getAttributeList(), null, key);
    }

    /**
     * Collect the attributes that a search form should offer as filter criteria: every searchable
     * top-level attribute (unchanged legacy behaviour, any type) plus every boolean-like attribute
     * nested inside a <b>Composite</b> whose inherited {@code searchable} flag is set. Nested booleans
     * are returned as lightweight same-class views renamed to their path key {@code <composite>_<boolean>}
     * (composite names joined by '_'), so the key a form field carries is exactly the key the DB search
     * records were written under. The view keeps its concrete class, so callers relying on {@code
     * instanceof BooleanAttribute} keep working. Lists ({@code MonoList}/{@code List}) are never descended,
     * matching the write side.
     * @param entity the entity (or type prototype) to inspect.
     * @return the ordered list of searchable attributes; never null.
     */
    public static List<AttributeInterface> collectSearchable(IApsEntity entity) {
        List<AttributeInterface> result = new ArrayList<>();
        if (null == entity) {
            return result;
        }
        walkSearchable(entity.getAttributeList(), null, null,
                (attribute, keyPath, labelPath, topLevel) ->
                        result.add(topLevel ? attribute : nestedBooleanView(attribute, keyPath)));
        return result;
    }

    /**
     * Build the human-readable label for every attribute {@link #collectSearchable} offers, keyed by
     * the same machine key. The label is the attribute's hierarchy joined by {@link #LABEL_SEPARATOR}
     * (e.g. {@code "compo > cmp_bool"}), reconstructed from the <b>real</b> tree boundaries - so it is
     * correct even when a composite or a boolean name itself contains a '_'. Callers (the search-form
     * JSPs) render this verbatim instead of splitting the flattened key, which would mis-segment such
     * names. Top-level attributes map to their own name (unchanged rendering). Insertion order matches
     * {@link #collectSearchable}.
     * @param entity the entity (or type prototype) to inspect.
     * @return a map from machine key to display label; never null.
     */
    public static Map<String, String> buildSearchLabels(IApsEntity entity) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (null == entity) {
            return labels;
        }
        walkSearchable(entity.getAttributeList(), null, null,
                (attribute, keyPath, labelPath, topLevel) -> labels.put(keyPath, labelPath));
        return labels;
    }

    /**
     * Log a {@code WARN} for every Composite-nested searchable boolean whose path has a segment name
     * containing the path delimiter '_'. Such a name makes the flattened key ambiguous - e.g. a boolean
     * {@code cmp_bool} in composite {@code compo} yields {@code compo_cmp_bool}, indistinguishable from a
     * boolean {@code bool} in composite {@code compo_cmp} - so it can collide with a differently
     * structured attribute (same DB {@code attrname} / Solr field). Called at content-type persist time
     * so authors are alerted before a colliding sibling is added. Detection only; nothing is rejected.
     * @param entity the entity type being persisted.
     */
    public static void logCollisionProneNestedBooleans(IApsEntity entity) {
        Map<String, String> collisionProne = findCollisionProneNestedBooleans(entity);
        for (Map.Entry<String, String> entry : collisionProne.entrySet()) {
            logger.warn("Nested boolean search key '{}' (attribute path '{}') has a segment name "
                    + "containing '_', the path delimiter; the flattened key can collide with a "
                    + "differently-structured attribute. Avoid '_' in composite/attribute names used "
                    + "for nested boolean search.", entry.getKey(), entry.getValue());
        }
    }

    /**
     * Pure detection behind {@link #logCollisionProneNestedBooleans}: the Composite-nested searchable
     * booleans whose path has a segment name containing '_' (the path delimiter), mapped {@code key ->
     * label}. Package-private for unit testing.
     */
    static Map<String, String> findCollisionProneNestedBooleans(IApsEntity entity) {
        Map<String, String> found = new LinkedHashMap<>();
        if (null == entity) {
            return found;
        }
        walkSearchable(entity.getAttributeList(), null, null, (attribute, keyPath, labelPath, topLevel) -> {
            if (topLevel) {
                return;
            }
            for (String segment : labelPath.split(Pattern.quote(LABEL_SEPARATOR))) {
                if (segment.contains("_")) {
                    found.put(keyPath, labelPath);
                    return;
                }
            }
        });
        return found;
    }

    /**
     * Single traversal shared by {@link #collectSearchable}, {@link #buildSearchLabels} and
     * {@link #logCollisionProneNestedBooleans}, so machine key and display label are always built from
     * the same segments and can never drift apart. Top level offers any active, searchable attribute
     * (legacy behaviour); below a Composite only searchable boolean-like leaves are offered. Lists
     * ({@code MonoList}/{@code List}) and other complex types are never descended.
     */
    private static void walkSearchable(List<AttributeInterface> attributes, String keyPath,
            String labelPath, SearchableVisitor visitor) {
        if (null == attributes) {
            return;
        }
        for (AttributeInterface attribute : attributes) {
            if (null == keyPath) {
                visitTopLevel(attribute, visitor);
            } else {
                visitNested(attribute, keyPath, labelPath, visitor);
            }
        }
    }

    private static void visitTopLevel(AttributeInterface attribute, SearchableVisitor visitor) {
        if (attribute.isActive() && attribute.isSearchable()) {
            visitor.visit(attribute, attribute.getName(), attribute.getName(), true);
        }
        if (attribute instanceof CompositeAttribute) {
            walkSearchable(((AbstractComplexAttribute) attribute).getAttributes(),
                    attribute.getName(), attribute.getName(), visitor);
        }
    }

    private static void visitNested(AttributeInterface attribute, String keyPath, String labelPath,
            SearchableVisitor visitor) {
        if (attribute.isSimple() && isIndexableNestedBoolean(attribute) && attribute.isSearchable()) {
            visitor.visit(attribute, keyPath + "_" + attribute.getName(),
                    labelPath + LABEL_SEPARATOR + attribute.getName(), false);
        } else if (attribute instanceof CompositeAttribute) {
            walkSearchable(((AbstractComplexAttribute) attribute).getAttributes(),
                    keyPath + "_" + attribute.getName(),
                    labelPath + LABEL_SEPARATOR + attribute.getName(), visitor);
        }
    }

    /**
     * Build a lightweight, same-class stand-in for a Composite-nested boolean, renamed to its path
     * key. A search form only needs the name (which becomes the form field / filter key), the type
     * (which drives the widget dispatch) and the {@code searchable} flag; it never touches the value,
     * handler or validation rules of this stand-in - so, unlike a full {@code getAttributePrototype()}
     * clone, this neither depends on the attribute having a handler nor drags along unused state.
     * @param source the real nested boolean-like attribute.
     * @param pathKey the full path key {@code <composite>_<boolean>} to expose as its name.
     * @return a new attribute of the same concrete class, so {@code instanceof BooleanAttribute} holds.
     */
    private static AttributeInterface nestedBooleanView(AttributeInterface source, String pathKey) {
        try {
            AttributeInterface view = source.getClass().getDeclaredConstructor().newInstance();
            view.setName(pathKey);
            view.setType(source.getType());
            view.setSearchable(source.isSearchable());
            return view;
        } catch (ReflectiveOperationException e) {
            throw new EntRuntimeException("Error creating nested boolean search view for '" + pathKey + "'", e);
        }
    }

    private static AttributeInterface resolve(List<AttributeInterface> attributes, String path, String key) {
        if (null == attributes) {
            return null;
        }
        for (int i = 0; i < attributes.size(); i++) {
            AttributeInterface attribute = attributes.get(i);
            if (attribute.isSimple()) {
                if (null != path && isIndexableNestedBoolean(attribute)
                        && key.equals(path + "_" + attribute.getName())) {
                    return attribute;
                }
            } else if (attribute instanceof CompositeAttribute) {
                String childPath = (null == path) ? attribute.getName() : path + "_" + attribute.getName();
                AttributeInterface found = resolve(((AbstractComplexAttribute) attribute).getAttributes(), childPath, key);
                if (null != found) {
                    return found;
                }
            }
            // Lists (MonoList/List) and any other complex type are intentionally not descended:
            // list-reached booleans are out of scope for path indexing.
        }
        return null;
    }

}
