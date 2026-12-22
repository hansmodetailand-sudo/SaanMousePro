package com.saan.mousepro;

interface IUserService {
    void destroy() = 16777114;
    void setScreen(int w, int h) = 1;
    oneway void touch(int action, int id, float x, float y) = 2;
    String shell(String cmd) = 3;
}
