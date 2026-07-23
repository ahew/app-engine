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

import java.util.List;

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

    private NestedBooleanSearchSupport() {
        // utility class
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
