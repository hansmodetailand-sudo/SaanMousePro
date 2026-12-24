package com.saan.mousepro;

interface IUserService {
    void destroy() = 16777114;
    void setScreen(int w, int h) = 1;
    oneway void touch(int action, int id, float x, float y) = 2;
    String shell(String cmd) = 3;
    oneway void camConfig(in float[] c) = 4;
    oneway void camMode(int m) = 5;
    oneway void camSens(float f) = 6;
    String rawStart() = 7;
    oneway void rawStop() = 8;
}
