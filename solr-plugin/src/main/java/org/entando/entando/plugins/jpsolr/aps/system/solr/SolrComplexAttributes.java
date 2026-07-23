/*
 * Copyright 2021-Present Entando Inc. (http://www.entando.com) All rights reserved.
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
package org.entando.entando.plugins.jpsolr.aps.system.solr;

import com.agiletec.aps.system.common.entity.model.attribute.AttributeInterface;
import com.agiletec.aps.system.common.entity.model.attribute.BooleanAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.ThreeStateAttribute;
import org.entando.entando.plugins.jpsolr.aps.system.solr.model.SolrFields;

/**
 * Shared rules for indexing boolean-like attributes (Boolean, CheckBox, ThreeState) nested inside
 * Composite attributes.
 *
 * <p>Kept in one place so the schema side ({@code SolrFieldsChecker}), the document side
 * ({@code IndexerDAO}) and the content-type settings report ({@code SolrSearchEngineManager}) build
 * identical field names and apply the same "is this boolean indexable" decision. Any divergence
 * would create fields the indexer never populates, or make the validity check loop forever.</p>
 *
 * <p>List and Monolist attributes are intentionally out of scope: booleans reached through a list
 * are never indexed as per-attribute fields.</p>
 *
 * <p>Public (rather than package-private) because {@code ContentTypeSettings}, which needs the
 * same type/value dispatch, lives in the {@code .model} sub-package.</p>
 */
public final class SolrComplexAttributes {

    private SolrComplexAttributes() {
    }

    /**
     * A boolean-like attribute ({@code BooleanAttribute} or a subclass — {@code CheckBoxAttribute},
     * {@code ThreeStateAttribute}) nested in a Composite is indexed when its {@code searchable} flag,
     * inherited from the content type, is set. This mirrors how top-level boolean-like attributes are
     * gated, so nested and top-level behave uniformly.
     */
    static boolean isIndexableCompositeBoolean(AttributeInterface attribute) {
        return attribute instanceof BooleanAttribute && attribute.isSearchable();
    }

    /**
     * The Solr field type for a boolean-like attribute. {@code ThreeStateAttribute} must be tested
     * before {@code BooleanAttribute} (it is a subclass): its third "uninitialized" state cannot be
     * represented in Solr's two-valued {@code BoolField}, so it is indexed as a non-analyzed {@code
     * string} field with the literal values {@code true}/{@code false}/{@code none}; plain {@code
     * BooleanAttribute}/{@code CheckBoxAttribute} are indexed as Solr {@code boolean}.
     */
    public static String solrType(AttributeInterface attribute) {
        if (attribute instanceof ThreeStateAttribute) {
            return SolrFields.TYPE_STRING;
        }
        return SolrFields.TYPE_BOOLEAN;
    }

    /**
     * The value to write for a boolean-like attribute. {@code ThreeStateAttribute}: {@code null}
     * (uninitialized) becomes the literal {@code "none"}, otherwise the lowercase string literal
     * {@code "true"}/{@code "false"}. Plain {@code BooleanAttribute}/{@code CheckBoxAttribute}:
     * {@code getValue()} already coerces {@code null} to {@code false}.
     */
    public static Object solrValue(AttributeInterface attribute) {
        if (attribute instanceof ThreeStateAttribute threeStateAttribute) {
            Boolean value = threeStateAttribute.getValue();
            return (null == value) ? "none" : value.toString();
        }
        return ((BooleanAttribute) attribute).getValue();
    }

    /**
     * Extends a composite name path with a child segment. The resulting field name is
     * "&lt;lang&gt;_&lt;path&gt;" (built by the callers), e.g. "en_complexAttrName_boolAttrName" for the boolean
     * "boolAttrName" nested in the composite "complexAttrName".
     */
    static String appendPath(String namePrefix, String name) {
        return namePrefix + "_" + name;
    }
}
