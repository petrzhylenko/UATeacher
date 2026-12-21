package ua.uateacher.service;

import ua.uateacher.contract.model.MeResponse;

/** The signed-in parent (ARCH-06 §4.2). */
public interface ParentService {
    MeResponse me();
}
