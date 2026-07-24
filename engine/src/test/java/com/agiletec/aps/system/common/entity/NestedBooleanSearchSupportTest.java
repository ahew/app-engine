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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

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

    // --- collectSearchable (search-form enumeration) -----------------------

    @Test
    void collectSearchable_shouldReturnEmptyForNullEntity() {
        assertTrue(NestedBooleanSearchSupport.collectSearchable(null).isEmpty());
    }

    @Test
    void collectSearchable_shouldKeepSearchableTopLevelAttributesUnchanged() {
        // any searchable top-level attribute is offered (legacy behaviour), non-searchable ones are not
        BooleanAttribute topFlag = booleanAttr("flag", true, Boolean.TRUE);
        MonoTextAttribute title = monoText("title", true);
        MonoTextAttribute hidden = monoText("hidden", false);
        ApsEntity entity = entity(topFlag, title, hidden);
        List<AttributeInterface> result = NestedBooleanSearchSupport.collectSearchable(entity);
        assertEquals(2, result.size());
        // top-level entries are the very same instances, never copied
        assertSame(topFlag, result.get(0));
        assertSame(title, result.get(1));
    }

    @Test
    void collectSearchable_shouldExposeCompositeNestedBooleanUnderPathKey() {
        BooleanAttribute certified = booleanAttr("certified", true, Boolean.TRUE);
        certified.setType("Boolean");
        ApsEntity entity = entity(composite("address", certified));
        List<AttributeInterface> result = NestedBooleanSearchSupport.collectSearchable(entity);
        assertEquals(1, result.size());
        AttributeInterface view = result.get(0);
        assertEquals("address_certified", view.getName());
        assertEquals("Boolean", view.getType());
        assertTrue(view.isSearchable());
        // same concrete class, so instanceof-based dispatch (JSP/EntityActionHelper) keeps working
        assertInstanceOf(BooleanAttribute.class, view);
        // it is a stand-in and the original attribute is left untouched
        assertNotSame(certified, view);
        assertEquals("certified", certified.getName());
    }

    @Test
    void collectSearchable_shouldExposeAllBooleanLikesNested() {
        ApsEntity entity = entity(composite("address",
                booleanAttr("b", true, Boolean.TRUE), checkBox("c", true), threeState("t", true)));
        List<AttributeInterface> result = NestedBooleanSearchSupport.collectSearchable(entity);
        assertEquals(3, result.size());
        assertEquals("address_b", result.get(0).getName());
        assertEquals("address_c", result.get(1).getName());
        assertEquals("address_t", result.get(2).getName());
    }

    @Test
    void collectSearchable_shouldExcludeNonSearchableNestedBoolean() {
        ApsEntity entity = entity(composite("address", booleanAttr("certified", false, Boolean.TRUE)));
        assertTrue(NestedBooleanSearchSupport.collectSearchable(entity).isEmpty());
    }

    @Test
    void collectSearchable_shouldExcludeNonBooleanNestedAttribute() {
        ApsEntity entity = entity(composite("address", monoText("note", true)));
        assertTrue(NestedBooleanSearchSupport.collectSearchable(entity).isEmpty());
    }

    @Test
    void collectSearchable_shouldResolveDeepCompositePath() {
        ApsEntity entity = entity(composite("a", composite("b", booleanAttr("c", true, Boolean.TRUE))));
        List<AttributeInterface> result = NestedBooleanSearchSupport.collectSearchable(entity);
        assertEquals(1, result.size());
        assertEquals("a_b_c", result.get(0).getName());
    }

    @Test
    void collectSearchable_shouldNotDescendLists() {
        ApsEntity listOfBoolean = entity(monolist("tags", booleanAttr("flag", true, Boolean.TRUE)));
        assertTrue(NestedBooleanSearchSupport.collectSearchable(listOfBoolean).isEmpty());

        ApsEntity listOfComposite = entity(monolist("rows",
                composite("row", booleanAttr("active", true, Boolean.TRUE))));
        assertTrue(NestedBooleanSearchSupport.collectSearchable(listOfComposite).isEmpty());
    }

    @Test
    void collectSearchable_shouldKeepBothTopLevelAndNested() {
        BooleanAttribute topFlag = booleanAttr("flag", true, Boolean.TRUE);
        ApsEntity entity = entity(topFlag, composite("address", booleanAttr("certified", true, Boolean.TRUE)));
        List<AttributeInterface> result = NestedBooleanSearchSupport.collectSearchable(entity);
        assertEquals(2, result.size());
        assertSame(topFlag, result.get(0));
        assertEquals("address_certified", result.get(1).getName());
    }

    // --- buildSearchLabels (hierarchical display labels) -------------------

    @Test
    void buildSearchLabels_shouldKeepSegmentBoundariesWhenNameContainsUnderscore() {
        // the reported defect: composite "compo" + boolean "cmp_bool" must read "compo > cmp_bool",
        // NOT "compo > cmp > bool" - the label is built from the real tree, not by splitting the key
        BooleanAttribute cmpBool = booleanAttr("cmp_bool", true, Boolean.TRUE);
        ApsEntity entity = entity(composite("compo", cmpBool));
        Map<String, String> labels = NestedBooleanSearchSupport.buildSearchLabels(entity);
        assertEquals(1, labels.size());
        assertEquals("compo > cmp_bool", labels.get("compo_cmp_bool"));
    }

    @Test
    void buildSearchLabels_shouldRenderDeepHierarchy() {
        ApsEntity entity = entity(composite("a", composite("b", booleanAttr("c", true, Boolean.TRUE))));
        assertEquals("a > b > c", NestedBooleanSearchSupport.buildSearchLabels(entity).get("a_b_c"));
    }

    @Test
    void buildSearchLabels_shouldLabelTopLevelByItsOwnName() {
        ApsEntity entity = entity(booleanAttr("flag", true, Boolean.TRUE), monoText("title", true));
        Map<String, String> labels = NestedBooleanSearchSupport.buildSearchLabels(entity);
        assertEquals("flag", labels.get("flag"));
        assertEquals("title", labels.get("title"));
    }

    @Test
    void buildSearchLabels_keyAndLabelShareTheSameSegments() {
        // alignment invariant: substituting the label separator back to '_' reproduces the key exactly,
        // for every entry - guarantees label and machine key never drift
        ApsEntity entity = entity(
                booleanAttr("flag", true, Boolean.TRUE),
                composite("compo", booleanAttr("cmp_bool", true, Boolean.TRUE)),
                composite("a", composite("b", booleanAttr("c", true, Boolean.TRUE))));
        Map<String, String> labels = NestedBooleanSearchSupport.buildSearchLabels(entity);
        for (Map.Entry<String, String> e : labels.entrySet()) {
            assertEquals(e.getKey(), e.getValue().replace(NestedBooleanSearchSupport.LABEL_SEPARATOR, "_"));
        }
    }

    @Test
    void buildSearchLabels_shouldNotDescendLists() {
        ApsEntity entity = entity(monolist("rows", composite("row", booleanAttr("active", true, Boolean.TRUE))));
        assertTrue(NestedBooleanSearchSupport.buildSearchLabels(entity).isEmpty());
    }

    // --- findCollisionProneNestedBooleans (B1 detection) -------------------

    @Test
    void findCollisionProne_shouldFlagUnderscoreInLeafName() {
        ApsEntity entity = entity(composite("compo", booleanAttr("cmp_bool", true, Boolean.TRUE)));
        Map<String, String> flagged = NestedBooleanSearchSupport.findCollisionProneNestedBooleans(entity);
        assertEquals(1, flagged.size());
        assertEquals("compo > cmp_bool", flagged.get("compo_cmp_bool"));
    }

    @Test
    void findCollisionProne_shouldFlagUnderscoreInCompositeName() {
        ApsEntity entity = entity(composite("compo_cmp", booleanAttr("bool", true, Boolean.TRUE)));
        assertTrue(NestedBooleanSearchSupport.findCollisionProneNestedBooleans(entity).containsKey("compo_cmp_bool"));
    }

    @Test
    void findCollisionProne_shouldBeEmptyForCleanNames() {
        ApsEntity entity = entity(composite("compo", booleanAttr("flag", true, Boolean.TRUE)));
        assertTrue(NestedBooleanSearchSupport.findCollisionProneNestedBooleans(entity).isEmpty());
    }

    @Test
    void findCollisionProne_shouldIgnoreTopLevelUnderscoreName() {
        // a top-level attribute is keyed by its own name; only nested-path composition can collide
        ApsEntity entity = entity(booleanAttr("top_flag", true, Boolean.TRUE));
        assertTrue(NestedBooleanSearchSupport.findCollisionProneNestedBooleans(entity).isEmpty());
    }

    // --- helpers -----------------------------------------------------------

    private MonoTextAttribute monoText(String name, boolean searchable) {
        MonoTextAttribute a = new MonoTextAttribute();
        a.setName(name);
        a.setSearchable(searchable);
        return a;
    }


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
