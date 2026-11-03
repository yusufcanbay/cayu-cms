package de.cayu.cms.core.setting.entity;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.MainEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Site-wide setting as key/value, e.g. site name, logo, colors, theme, imprint data.
 */
@Entity
@Table(name = "site_setting")
public class SiteSetting extends MainEntity {

    /** What the audit log names as the changed thing. */
    public static final String AUDIT_TYPE = "SiteSetting";

    @Id
    @Column(length = 100)
    private String key;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode value;

    public String getKey() { return this.key; }
    public void setKey(final String key) { this.key = key; }
    public JsonNode getValue() { return this.value; }
    public void setValue(final JsonNode value) { this.value = value; }
}
