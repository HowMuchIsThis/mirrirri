#version 330 core
in vec3 vPos;
flat in vec3 vNormal;
flat in int vBounces;
out vec4 fragColor;

uniform usampler3D uVoxels;     // ブロックの種類（0 = 空気）
uniform sampler3D uLight;       // 明るさ
uniform sampler2D uInfo;        // 種類ごとの形とテクスチャ番号
uniform sampler2DArray uTex;    // ブロックのテクスチャ
uniform vec3 uCamera;           // 立体データ内でのカメラ位置
uniform ivec3 uSize;
uniform float uDay;             // 0 = 夜, 1 = 昼

const float FAR = 1e9;

// 鏡の種類ごとの色味（反射するたびに掛かる）
vec3 tierTint(int n) {
    if (n <= 1) return vec3(0.96, 0.84, 0.76);   // 銅
    if (n <= 2) return vec3(0.88, 0.90, 0.91);   // 鉄
    if (n <= 4) return vec3(0.96, 0.91, 0.70);   // 金
    if (n <= 8) return vec3(0.82, 0.95, 0.95);   // ダイヤ
    return vec3(0.92, 0.88, 0.97);               // 合わせ鏡の結晶
}

vec3 skyColor(vec3 d) {
    float h = clamp(d.y, 0.0, 1.0);
    vec3 day = mix(vec3(0.72, 0.83, 1.0), vec3(0.45, 0.65, 1.0), h);
    vec3 night = mix(vec3(0.04, 0.05, 0.09), vec3(0.01, 0.01, 0.03), h);
    return mix(night, day, uDay);
}

bool inside(ivec3 c) {
    return all(greaterThanEqual(c, ivec3(0))) && all(lessThan(c, uSize));
}

float lightAt(ivec3 c) {
    float l = inside(c) ? texelFetch(uLight, c, 0).r * 255.0 / 15.0 : uDay;
    return 0.06 + 0.94 * pow(clamp(l, 0.0, 1.0), 1.5);
}

// 箱との交差。当たれば距離と面の向きを返す
bool hitBox(vec3 ro, vec3 inv, vec3 lo, vec3 hi, out float t, out vec3 n) {
    vec3 a = (lo - ro) * inv;
    vec3 b = (hi - ro) * inv;
    vec3 mn = min(a, b);
    vec3 mx = max(a, b);
    float t0 = max(max(mn.x, mn.y), mn.z);
    float t1 = min(min(mx.x, mx.y), mx.z);
    t = t0;
    n = vec3(0.0);
    if (mn.x >= mn.y && mn.x >= mn.z) n.x = -sign(inv.x);
    else if (mn.y >= mn.z) n.y = -sign(inv.y);
    else n.z = -sign(inv.z);
    return t1 >= t0 && t0 > 0.0;
}

vec2 faceUV(vec3 p, vec3 n) {
    if (abs(n.y) > 0.5) return vec2(p.x, p.z);
    if (abs(n.x) > 0.5) return vec2(n.x > 0.0 ? 1.0 - p.z : p.z, 1.0 - p.y);
    return vec2(n.z > 0.0 ? p.x : 1.0 - p.x, 1.0 - p.y);
}

float faceShade(vec3 n) {
    if (n.y > 0.5) return 1.0;
    if (n.y < -0.5) return 0.5;
    return abs(n.z) > 0.5 ? 0.8 : 0.6;
}

void main() {
    int remaining = max(vBounces - 1, 0);
    vec3 N = vNormal;
    vec3 ro = uCamera + vPos + N * 0.002;
    vec3 rd = reflect(normalize(vPos), N);

    vec3 through = tierTint(vBounces);  // 反射するたびに少しだけ暗くなる
    vec3 sum = vec3(0.0);
    bool done = false;

    for (int bounce = 0; bounce < 32 && !done; bounce++) {
        vec3 safe = mix(rd, vec3(1e-6), lessThan(abs(rd), vec3(1e-6)));
        vec3 inv = 1.0 / safe;
        ivec3 cell = ivec3(floor(ro));
        ivec3 stp = ivec3(sign(safe));
        vec3 tDelta = abs(inv);
        vec3 tMax = (vec3(cell) + max(sign(safe), 0.0) - ro) * inv;
        bool mirrored = false;
        bool wasWater = false;

        for (int i = 0; i < 260; i++) {
            if (!inside(cell)) break;
            uint id = texelFetch(uVoxels, cell, 0).r;
            if (id == 0u) wasWater = false;
            if (id != 0u) {
                int row = int(id);
                vec4 lo = texelFetch(uInfo, ivec2(0, row), 0);   // xyz, 形(0=箱 1=十字 2=水 3=発光)
                vec4 hi = texelFetch(uInfo, ivec2(1, row), 0);   // xyz, 鏡の反射回数
                vec4 tex = texelFetch(uInfo, ivec2(2, row), 0);  // 上, 横, 下
                vec4 tint = texelFetch(uInfo, ivec2(3, row), 0); // 色, 色を付ける面(0=全部 1=上だけ)
                int kind = int(lo.w + 0.5);
                vec3 base = vec3(cell);
                float t;
                vec3 n;

                if (kind == 1) {
                    // 草花は斜めに交差する2枚の板
                    vec3 o = ro - base;
                    float best = FAR;
                    vec4 col = vec4(0.0);
                    for (int k = 0; k < 2; k++) {
                        float denom = k == 0 ? safe.x - safe.z : safe.x + safe.z;
                        if (abs(denom) < 1e-6) continue;
                        float s = k == 0 ? (o.z - o.x) / denom : (1.0 - o.x - o.z) / denom;
                        vec3 p = o + safe * s;
                        if (s <= 0.0 || s >= best || any(lessThan(p, vec3(0.0))) || any(greaterThan(p, vec3(1.0)))) continue;
                        vec4 c = textureLod(uTex, vec3(p.x, 1.0 - p.y, tex.y), 0.0);
                        if (c.a > 0.5) { best = s; col = c; }
                    }
                    if (best < FAR) {
                        sum += through * col.rgb * tint.rgb * lightAt(cell);
                        done = true;
                        break;
                    }
                } else if (hitBox(ro, inv, base + lo.xyz, base + hi.xyz, t, n)) {
                    vec3 hp = ro + safe * t;
                    vec3 local = hp - base;
                    int mirrorLevel = int(hi.w + 0.5);
                    if (mirrorLevel > 0) {
                        if (remaining > 0) {
                            remaining--;
                            through *= tierTint(mirrorLevel);
                            rd = reflect(rd, n);
                            ro = hp + n * 0.002;
                            mirrored = true;
                        } else {
                            // 反射回数を使い切った鏡は、くもった銀色に見える
                            sum += through * vec3(0.55, 0.60, 0.64) * faceShade(n) * lightAt(cell);
                            done = true;
                        }
                        break;
                    }
                    float layer = n.y > 0.5 ? tex.x : (n.y < -0.5 ? tex.z : tex.y);
                    vec4 c = textureLod(uTex, vec3(faceUV(local, n), layer), 0.0);
                    vec3 rgb = c.rgb;
                    if (tint.a < 0.5 || n.y > 0.5) rgb *= tint.rgb;
                    float light = kind == 3 ? 1.0 : lightAt(cell + ivec3(n)) * faceShade(n);
                    if (kind == 2) {
                        // 水は透かして奥も描く
                        if (!wasWater) {
                            sum += through * rgb * light * 0.55;
                            through *= 0.45;
                        }
                        wasWater = true;
                    } else if (c.a > 0.1) {
                        sum += through * rgb * light;
                        done = true;
                        break;
                    }
                }
            }
            if (tMax.x < tMax.y && tMax.x < tMax.z) { cell.x += stp.x; tMax.x += tDelta.x; }
            else if (tMax.y < tMax.z) { cell.y += stp.y; tMax.y += tDelta.y; }
            else { cell.z += stp.z; tMax.z += tDelta.z; }
        }

        if (!mirrored && !done) {
            sum += through * skyColor(rd);
            done = true;
        }
    }
    fragColor = vec4(sum, 1.0);
}
