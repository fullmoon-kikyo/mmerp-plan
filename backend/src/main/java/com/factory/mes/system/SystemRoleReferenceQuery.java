package com.factory.mes.system;

/** Implemented by owning modules; system never imports their persistence. */
public interface SystemRoleReferenceQuery { boolean referencesRole(long roleId); }
