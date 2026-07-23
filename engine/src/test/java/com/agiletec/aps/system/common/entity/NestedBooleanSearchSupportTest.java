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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import com.agiletec.aps.system.common.entity.model.ApsEntity;
import com.agiletec.aps.system.common.entity.model.attribute.AttributeInterface;
import com.agiletec.aps.system.common.entity.model.attribute.BooleanAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.CheckBoxAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.CompositeAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.MonoListAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.MonoTextAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.ThreeStateAttribute;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link NestedBooleanSearchSupport} - the shared logic used to index/resolve
 * boolean attributes nested inside a Composite in the DB search tables (Solr-disabled path).
 */
class NestedBooleanSearchSupportTest {

    @Test
    void isIndexableNestedBoolean_shouldAcceptAllBooleanLikes() {
        assertTrue(NestedBooleanSearchSupport.isIndexableNestedBoolean(booleanAttr("b", true, Boolean.TRUE)));
        assertTrue(NestedBooleanSearchSupport.isIndexableNestedBoolean(checkBox("c", true)));
        assertTrue(NestedBooleanSearchSupport.isIndexableNestedBoolean(threeState("t", true)));
        assertFalse(NestedBooleanSearchSupport.isIndexableNestedBoolean(new MonoTextAttribute()));
        assertFalse(NestedBooleanSearchSupport.isIndexableNestedBoolean(null));
    }

    @Test
    void shouldResolveCompositeNestedBoolean() {
        BooleanAttribute certified = booleanAttr("certified", true, Boolean.TRUE);
        ApsEntity entity = entity(composite("address", certified));
        assertSame(certified, NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_certified"));
    }

    @Test
    void shouldResolveDeepCompositePath() {
        BooleanAttribute leaf = booleanAttr("c", true, Boolean.TRUE);
        ApsEntity entity = entity(composite("a", composite("b", leaf)));
        assertSame(leaf, NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "a_b_c"));
    }

    @Test
    void shouldReturnNullForUnknownKey() {
        ApsEntity entity = entity(composite("address", booleanAttr("certified", true, Boolean.TRUE)));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_missing"));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "nope"));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(null, "address_certified"));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, null));
    }

    @Test
    void shouldResolveNestedCheckBoxAndThreeState() {
        CheckBoxAttribute verified = checkBox("verified", true);
        ThreeStateAttribute maybe = threeState("maybe", true);
        ApsEntity entity = entity(composite("address", verified, maybe));
        assertSame(verified, NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_verified"));
        assertSame(maybe, NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_maybe"));
    }

    @Test
    void shouldNotResolveListReachedBoolean() {
        ApsEntity listOfBoolean = entity(monolist("tags", booleanAttr("flag", true, Boolean.TRUE)));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(listOfBoolean, "tags_flag"));

        ApsEntity listOfComposite = entity(monolist("rows", composite("row", booleanAttr("active", true, Boolean.TRUE))));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(listOfComposite, "rows_row_active"));
    }

    @Test
    void shouldNotResolveTopLevelAttribute() {
        // the resolver only matches nested booleans; top-level precedence is handled by the caller
        ApsEntity entity = entity(booleanAttr("flag", true, Boolean.TRUE));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "flag"));
    }

    @Test
    void shouldSkipCompositeWithNullChildrenList() {
        CompositeAttribute composite = spy(composite("address", booleanAttr("certified", true, Boolean.TRUE)));
        when(composite.getAttributes()).thenReturn(null);
        ApsEntity entity = entity(composite);
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_certified"));
    }

    @Test
    void shouldNotResolveNestedNonBooleanAttribute() {
        // a non boolean-like simple attribute nested in a Composite is never eligible, whatever the key
        MonoTextAttribute note = new MonoTextAttribute();
        note.setName("note");
        ApsEntity entity = entity(composite("address", note));
        assertNull(NestedBooleanSearchSupport.resolveNestedBooleanByKey(entity, "address_note"));
    }

    // --- helpers -----------------------------------------------------------

    private BooleanAttribute booleanAttr(String name, boolean searchable, Boolean value) {
        BooleanAttribute a = new BooleanAttribute();
        a.setName(name);
        a.setSearchable(searchable);
        a.setBooleanValue(value);
        return a;
    }

    private CheckBoxAttribute checkBox(String name, boolean searchable) {
        CheckBoxAttribute a = new CheckBoxAttribute();
        a.setName(name);
        a.setSearchable(searchable);
        return a;
    }

    private ThreeStateAttribute threeState(String name, boolean searchable) {
        ThreeStateAttribute a = new ThreeStateAttribute();
        a.setName(name);
        a.setSearchable(searchable);
        return a;
    }

    private CompositeAttribute composite(String name, AttributeInterface... children) {
        CompositeAttribute c = new CompositeAttribute();
        c.setName(name);
        for (AttributeInterface child : children) {
            c.getAttributes().add(child);
        }
        return c;
    }

    private MonoListAttribute monolist(String name, AttributeInterface... elements) {
        MonoListAttribute list = new MonoListAttribute();
        list.setName(name);
        for (AttributeInterface element : elements) {
            list.getAttributes().add(element);
        }
        return list;
    }

    private ApsEntity entity(AttributeInterface... attributes) {
        ApsEntity entity = new ApsEntity();
        entity.setTypeCode("TST");
        for (AttributeInterface attribute : attributes) {
            entity.addAttribute(attribute);
        }
        return entity;
    }

}
