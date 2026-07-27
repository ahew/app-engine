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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.entando.entando.ent.util.EntLogging.EntLogger;
import org.entando.entando.ent.util.EntLogging.EntLogFactory;

import com.agiletec.aps.system.common.AbstractDAO;
import com.agiletec.aps.system.common.entity.model.ApsEntityRecord;
import com.agiletec.aps.system.common.entity.model.AttributeSearchInfo;
import com.agiletec.aps.system.common.entity.model.IApsEntity;
import com.agiletec.aps.system.common.entity.model.attribute.AbstractComplexAttribute;
import com.agiletec.aps.system.common.entity.model.attribute.AttributeInterface;
import com.agiletec.aps.system.common.entity.model.attribute.CompositeAttribute;
import org.entando.entando.ent.exception.EntException;
import com.agiletec.aps.system.services.lang.ILangManager;
import java.sql.SQLException;

/**
 * Abstract DAO class used for the management of the ApsEntities.
 * @author E.Santoboni
 */
public abstract class AbstractEntityDAO extends AbstractDAO implements IEntityDAO {

	private static final EntLogger _logger =  EntLogFactory.getSanitizedLogger(AbstractEntityDAO.class);
	
	@Override
	public void addEntity(IApsEntity entity) {
		Connection conn = null;
		try {
			conn = this.getConnection();
			conn.setAutoCommit(false);
			this.executeAddEntity(entity, conn);
			conn.commit();
		} catch (Throwable t) {
			this.executeRollback(conn);
			_logger.error("Error adding new entity",  t);
			throw new RuntimeException("Error adding new entity", t);
		} finally {
			this.closeConnection(conn);
		}
	}
	
	protected void executeAddEntity(IApsEntity entity, Connection conn) throws Throwable {
		PreparedStatement stat = null;
		try {
			stat = conn.prepareStatement(this.getAddEntityRecordQuery());
			this.buildAddEntityStatement(entity, stat);
			stat.executeUpdate();
			this.addEntitySearchRecord(entity.getId(), entity, conn);
			this.addEntityAttributeRoleRecord(entity.getId(), entity, conn);
		} catch (Throwable t) {
			throw t;
		} finally {
			this.closeDaoResources(null, stat);
		}
	}
	
	protected abstract String getAddEntityRecordQuery();
	
	protected abstract void buildAddEntityStatement(IApsEntity entity, PreparedStatement stat) throws Throwable;
	
	@Override
	public void deleteEntity(String entityId) {
		Connection conn = null;
		try {
			conn = this.getConnection();
			conn.setAutoCommit(false);
			this.executeDeleteEntity(entityId, conn);
			conn.commit();
		} catch (Throwable t) {
			_logger.error("Error deleting the entity by id '{}'", entityId,  t);
			throw new RuntimeException("Error deleting the entity by id", t);
		} finally {
			closeConnection(conn);
		}
	}
	
	protected void executeDeleteEntity(String entityId, Connection conn) throws Throwable {
		this.deleteRecordsByEntityId(entityId, this.getRemovingSearchRecordQuery(), conn);
		this.deleteRecordsByEntityId(entityId, this.getRemovingAttributeRoleRecordQuery(), conn);
		this.deleteRecordsByEntityId(entityId, this.getDeleteEntityRecordQuery(), conn);
	}
	
	protected abstract String getDeleteEntityRecordQuery();
	
	@Override
	public void updateEntity(IApsEntity entity) {
		Connection conn = null;
		try {
			conn = this.getConnection();
			conn.setAutoCommit(false);
			this.executeUpdateEntity(entity, conn);
			conn.commit();
		} catch (Throwable t) {
			this.executeRollback(conn);
			_logger.error("Error updating entity",  t);
			throw new RuntimeException("Error updating entity", t);
		} finally {
			this.closeConnection(conn);
		}
	}
	
	protected void executeUpdateEntity(IApsEntity entity, Connection conn) throws Throwable {
		PreparedStatement stat = null;
		try {
			this.deleteRecordsByEntityId(entity.getId(), this.getRemovingSearchRecordQuery(), conn);
			this.deleteRecordsByEntityId(entity.getId(), this.getRemovingAttributeRoleRecordQuery(), conn);
			stat = conn.prepareStatement(this.getUpdateEntityRecordQuery());
			this.buildUpdateEntityStatement(entity, stat);
			stat.executeUpdate();
			this.addEntitySearchRecord(entity.getId(), entity, conn);
			this.addEntityAttributeRoleRecord(entity.getId(), entity, conn);
		} catch (Throwable t) {
			throw t;
		} finally {
			this.closeDaoResources(null, stat);
		}
	}
	
	protected abstract String getUpdateEntityRecordQuery();
	
	protected abstract void buildUpdateEntityStatement(IApsEntity entity, PreparedStatement stat) throws Throwable;
	
	@Override
	public ApsEntityRecord loadEntityRecord(String id) {
		Connection conn = null;
		PreparedStatement stat = null;
		ResultSet res = null;
		ApsEntityRecord entityRecord = null;
		try {
			conn = this.getConnection();
			stat = conn.prepareStatement(this.getLoadEntityRecordQuery());
			stat.setString(1, id);
			res = stat.executeQuery();
			if (res.next()) {
				entityRecord = this.createEntityRecord(res);
			}
		} catch (Throwable t) {
			_logger.error("Error loading entity record '{}'", id,  t);
			throw new RuntimeException("Error loading entity record", t);
		} finally {
			closeDaoResources(res, stat, conn);
		}
		return entityRecord;
	}
	
	protected abstract String getLoadEntityRecordQuery();
	
	protected abstract ApsEntityRecord createEntityRecord(ResultSet res) throws Throwable;
	
	@Override
	public void reloadEntitySearchRecords(String id, IApsEntity entity) {
		Connection conn = null;
		try {
			conn = this.getConnection();
			conn.setAutoCommit(false);
			this.executeReloadEntitySearchRecords(id, entity, conn);
			conn.commit();
		} catch (Throwable t) {
			this.executeRollback(conn);
			_logger.error("Error detected while reloading references",  t);
			throw new RuntimeException("Error detected while reloading references", t);
		} finally {
			this.closeConnection(conn);
		}
	}
	
	protected void executeReloadEntitySearchRecords(String id, IApsEntity entity, Connection conn) throws Throwable {
		this.deleteRecordsByEntityId(id, this.getRemovingSearchRecordQuery(), conn);
		this.deleteRecordsByEntityId(id, this.getRemovingAttributeRoleRecordQuery(), conn);
		this.addEntitySearchRecord(id, entity, conn);
		this.addEntityAttributeRoleRecord(id, entity, conn);
	}
	
	protected void addEntitySearchRecord(String id, IApsEntity entity, Connection conn) throws EntException {
		PreparedStatement stat = null;
		try {
			stat = conn.prepareStatement(this.getAddingSearchRecordQuery());
			this.addEntitySearchRecord(id, entity, stat);
		} catch (Throwable t) {
			_logger.error("Error while adding a new record",  t);
			throw new RuntimeException("Error while adding a new record", t);
		} finally {
			closeDaoResources(null, stat);
		}
	}
	
	protected void addEntitySearchRecord(String id, IApsEntity entity, PreparedStatement stat) throws Throwable {
		List<AttributeInterface> attributes = entity.getAttributeList();
		for (int i = 0; i < attributes.size(); i++) {
			this.addAttributeSearchRecord(id, attributes.get(i), null, false, stat);
		}
		stat.executeBatch();
	}

	/**
	 * Recursively add the search records of an attribute. Elementary attributes are indexed exactly as
	 * before (by their own name, when searchable). Complex attributes are traversed to reach their
	 * elementary attributes - preserving the historical "flattened" behaviour - with one addition: a
	 * plain boolean attribute nested inside a <b>Composite</b> is indexed under the path key
	 * <code>&lt;composite&gt;_&lt;boolean&gt;</code> to avoid name collisions. {@code CheckBoxAttribute}
	 * and {@code ThreeStateAttribute} are excluded, and a boolean reached through a List/Monolist keeps
	 * the legacy plain-name behaviour (its path is not built).
	 * @param id the entity id.
	 * @param attribute the attribute to process.
	 * @param path the composite name path accumulated so far ('_'-joined), or null when at top level.
	 * @param listAncestor true when a List/Monolist is on the ancestry chain (disables path building).
	 * @param stat the batch statement to fill.
	 * @throws Throwable in case of error.
	 */
	private void addAttributeSearchRecord(String id, AttributeInterface attribute, String path,
			boolean listAncestor, PreparedStatement stat) throws Throwable {
		if (attribute.isSimple()) {
			this.addSimpleAttributeSearchRecord(id, attribute, path, listAncestor, stat);
		} else {
			this.descendComplexAttributeSearchRecords(id, attribute, path, listAncestor, stat);
		}
	}

	private void addSimpleAttributeSearchRecord(String id, AttributeInterface attribute, String path,
			boolean listAncestor, PreparedStatement stat) throws SQLException {
		if (!attribute.isSearchable()) {
			return;
		}
		List<AttributeSearchInfo> infos = attribute.getSearchInfos(this.getLangManager().getLangs());
		if (null == infos) {
			return;
		}
		String attrName = (!listAncestor && null != path
				&& NestedBooleanSearchSupport.isIndexableNestedBoolean(attribute))
				? path + "_" + attribute.getName()
				: attribute.getName();
		this.addAttributeSearchInfoRecords(id, attrName, infos, stat);
	}

	private void descendComplexAttributeSearchRecords(String id, AttributeInterface attribute, String path,
			boolean listAncestor, PreparedStatement stat) throws Throwable {
		List<AttributeInterface> children = ((AbstractComplexAttribute) attribute).getAttributes();
		if (null == children) {
			return;
		}
		boolean composite = (attribute instanceof CompositeAttribute) && !listAncestor;
		String childPath = null;

		if (composite) {
			childPath = (path == null)
					? attribute.getName()
					: path + "_" + attribute.getName();
		}
		boolean childListAncestor = listAncestor || !(attribute instanceof CompositeAttribute);
		for (AttributeInterface child : children) {
			this.addAttributeSearchRecord(id, child, childPath, childListAncestor, stat);
		}
	}

	private void addAttributeSearchInfoRecords(String id, String attrName,
			List<AttributeSearchInfo> infos, PreparedStatement stat) throws SQLException {
		// id and attrname are invariant across the info rows of this attribute; set them once and let
		// the per-row columns (3-6) be overwritten each iteration before addBatch().
		stat.setString(1, id);
		stat.setString(2, attrName);
		for (AttributeSearchInfo searchInfo : infos) {
			stat.setString(3, searchInfo.getString());
			if (searchInfo.getDate() != null) {
				stat.setTimestamp(4, new java.sql.Timestamp(searchInfo.getDate().getTime()));
			} else {
				stat.setDate(4, null);
			}
			stat.setBigDecimal(5, searchInfo.getBigDecimal());
			stat.setString(6, searchInfo.getLangCode());
			stat.addBatch();
		}
	}
	
	protected void addEntityAttributeRoleRecord(String id, IApsEntity entity, Connection conn) {
		PreparedStatement stat = null;
		try {
			stat = conn.prepareStatement(this.getAddingAttributeRoleRecordQuery());
			this.addEntityAttributeRoleRecord(id, entity, stat);
		} catch (Throwable t) {
			_logger.error("Error while adding a new attribute role record",  t);
			throw new RuntimeException("Error while adding a new attribute role record", t);
		} finally {
			closeDaoResources(null, stat);
		}
	}
	
	protected void addEntityAttributeRoleRecord(String id, IApsEntity entity, PreparedStatement stat) throws Throwable {
		List<AttributeInterface> attributes = entity.getAttributeList();
		for (int i = 0; i < attributes.size(); i++) {
			AttributeInterface currAttribute = attributes.get(i);
			String[] roleNames = currAttribute.getRoles();
			if (null != roleNames && roleNames.length > 0) {
				for (int j = 0; j < roleNames.length; j++) {
					String roleName = roleNames[j];
					stat.setString(1, id);
					stat.setString(2, currAttribute.getName());
					stat.setString(3, roleName);
					stat.addBatch();
					stat.clearParameters();
				}
			}
		}
		stat.executeBatch();
	}
	
	protected void deleteEntitySearchRecord(String id, Connection conn) throws EntException {
		this.deleteRecordsByEntityId(id, this.getRemovingSearchRecordQuery(), conn);
	}
	
	/**
	 * 'Utility' method. Delete entity records by entity id
	 * @param entityId the entity id to use for deleting records.
	 * @param query The sql query
	 * @param conn The connection.
	 */
	protected void deleteRecordsByEntityId(String entityId, String query, Connection conn) {
		PreparedStatement stat = null;
		try {
			stat = conn.prepareStatement(query);
			stat.setString(1, entityId);
			stat.executeUpdate();
		} catch (Throwable t) {
			_logger.error("Error deleting entity records by id '{}'", entityId,  t);
			throw new RuntimeException("Error deleting entity records by id " + entityId, t);
		} finally {
			closeDaoResources(null, stat);
		}
	}
	
	/**
	 * @deprecated deprecated from jAPS 2.0 version 2.0.9
	 */
	@Override
	public List<String> getAllEntityId() {
		Connection conn = null;
		Statement stat = null;
		ResultSet res = null;
		List<String> entitiesId = new ArrayList<>();
		try {
			conn = this.getConnection();
			stat = conn.createStatement();
			res = stat.executeQuery(this.getExtractingAllEntityIdQuery());
			while (res.next()) {
				entitiesId.add(res.getString(1));
			}
		} catch (EntException | SQLException t) {
			_logger.error("Error retrieving the list of entity IDs",  t);
			throw new RuntimeException("Error retrieving the list of entity IDs", t);
		} finally {
			closeDaoResources(res, stat, conn);
		}
		return entitiesId;
	}

	/**
	 * Return the specific query to add a new record of informations in the
	 * support database.
	 * The query must respect the following positions of the elements:<br />
	 * Position 1: entity ID<br />
	 * Position 2: attribute name<br />
	 * Position 3: searchable string<br />
	 * Position 4: searchable data<br />
	 * Position 5: searchable number<br />
	 * Position 6: Language code
	 * @return the query to add a look up record for the entity search. 
	 */
	protected abstract String getAddingSearchRecordQuery();
	
	protected abstract String getAddingAttributeRoleRecordQuery();
	
	/**
	 * Return the query to delete the record associated to an entity. The returned query will only need
	 * the declaration of the ID of the entity to delete.
	 * @return  The query to delete the look up record of a single entity.
	 */
	protected abstract String getRemovingSearchRecordQuery();
	
	protected abstract String getRemovingAttributeRoleRecordQuery();
	
	/**
	 * Return the query that extracts the list of entity IDs.
	 * @return The query that extracts the list of entity IDs.
	 * @deprecated As of jAPS 2.0 version 2.0.9
	 */
	protected abstract String getExtractingAllEntityIdQuery();
	
	protected ILangManager getLangManager() {
		return _langManager;
	}
	public void setLangManager(ILangManager langManager) {
		this._langManager = langManager;
	}
	
	private ILangManager _langManager;
	
}
