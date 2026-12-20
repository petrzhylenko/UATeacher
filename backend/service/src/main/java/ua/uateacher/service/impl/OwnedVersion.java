package ua.uateacher.service.impl;

import ua.uateacher.persistence.jpa.entity.Curriculum;
import ua.uateacher.persistence.jpa.entity.CurriculumVersion;

/** A curriculum version with its curriculum (the curriculum's household decides who may change it). */
record OwnedVersion(CurriculumVersion version, Curriculum curriculum) {}
