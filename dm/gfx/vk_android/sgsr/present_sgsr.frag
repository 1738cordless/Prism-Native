#version 450
//============================================================================================================
//                  Copyright (c) 2023-2025, Qualcomm Innovation Center, Inc. All rights reserved.
//                              SPDX-License-Identifier: BSD-3-Clause
//============================================================================================================
// Snapdragon Game Super Resolution 1 (SGSR 1) single-pass present fragment shader (DM_VK_FSR=2).
// Ported from Qualcomm's sgsr1_shader_mobile_edge_direction.frag (BSD-3-Clause) to draw directly into the
// swapchain image with letterbox, crop, pre-rotation, and adjustable EdgeSharpness (no intermediate image).
precision mediump float;
precision highp int;

layout(set = 0, binding = 0) uniform mediump sampler2D ps0;
layout(push_constant) uniform P {
    highp vec4 vp;     // 1/im_w, 1/im_h, im_w, im_h
    highp vec4 crop;   // u0, v0, du_per_px, dv_per_px
    ivec4 m;           // pre-rotation matrix: p = q.x * m.xy + q.y * m.zw + t
    ivec2 t;           // letterbox offset
    float sharp;       // EdgeSharpness (1.0 pure Lanczos2 .. 2.0 Qualcomm default .. 2.2 max)
    float pad;
} pc;
layout(location = 0) out vec4 o;

#define OperationMode 1
#define UseEdgeDirection
#define EdgeThreshold (8.0 / 255.0)

float fastLanczos2(float x)
{
    float wA = x - 4.0;
    float wB = x * wA - wA;
    wA *= wA;
    return wB * wA;
}

vec2 weightY(float dx, float dy, float c, vec3 data)
{
    float std = data.x;
    vec2 dir = data.yz;
    float edgeDis = (dx * dir.y) + (dy * dir.x);
    float x = ((dx * dx) + (dy * dy)) + ((edgeDis * edgeDis) * ((clamp((c * c) * std, 0.0, 1.0) * 0.7) - 1.0));
    float w = fastLanczos2(x);
    return vec2(w, w * c);
}

vec2 edgeDirection(vec4 left, vec4 right)
{
    float RxLz = right.x - left.z;
    float RwLy = right.w - left.y;
    vec2 delta = vec2(RxLz + RwLy, RxLz - RwLy);
    float lengthInv = inversesqrt((delta.x * delta.x + 3.075740e-05) + (delta.y * delta.y));
    return delta * lengthInv;
}

void main()
{
    ivec2 q = ivec2(gl_FragCoord.xy);
    highp vec2 p = vec2(q.x * pc.m.xy + q.y * pc.m.zw + pc.t);
    highp vec2 uv = pc.crop.xy + (p + 0.5) * pc.crop.zw;

    vec4 color;
    color.xyz = textureLod(ps0, uv, 0.0).xyz;
    color.w = 1.0;

    highp vec2 imgCoord = (uv * pc.vp.zw) + vec2(-0.5, 0.5);
    highp vec2 imgCoordPixel = floor(imgCoord);
    highp vec2 coord = imgCoordPixel * pc.vp.xy;
    vec2 pl = imgCoord - imgCoordPixel;
    vec4 left = textureGather(ps0, coord, OperationMode);

    float edgeVote = abs(left.z - left.y) + abs(color[OperationMode] - left.y) + abs(color[OperationMode] - left.z);
    if (edgeVote > EdgeThreshold)
    {
        coord.x += pc.vp.x;
        vec4 right = textureGather(ps0, coord + vec2(pc.vp.x, 0.0), OperationMode);
        vec4 upDown;
        upDown.xy = textureGather(ps0, coord + vec2(0.0, -pc.vp.y), OperationMode).wz;
        upDown.zw = textureGather(ps0, coord + vec2(0.0, pc.vp.y), OperationMode).yx;

        float mean = (left.y + left.z + right.x + right.w) * 0.25;
        left -= vec4(mean);
        right -= vec4(mean);
        upDown -= vec4(mean);
        color.w = color[OperationMode] - mean;

        float sum = (abs(left.x) + abs(left.y) + abs(left.z) + abs(left.w))
                  + (abs(right.x) + abs(right.y) + abs(right.z) + abs(right.w))
                  + (abs(upDown.x) + abs(upDown.y) + abs(upDown.z) + abs(upDown.w));
        float sumMean = 1.014185e+01 / max(sum, 1e-6);
        float std = sumMean * sumMean;
        vec3 data = vec3(std, edgeDirection(left, right));

        vec2 aWY = weightY(pl.x, pl.y + 1.0, upDown.x, data);
        aWY += weightY(pl.x - 1.0, pl.y + 1.0, upDown.y, data);
        aWY += weightY(pl.x - 1.0, pl.y - 2.0, upDown.z, data);
        aWY += weightY(pl.x, pl.y - 2.0, upDown.w, data);
        aWY += weightY(pl.x + 1.0, pl.y - 1.0, left.x, data);
        aWY += weightY(pl.x, pl.y - 1.0, left.y, data);
        aWY += weightY(pl.x, pl.y, left.z, data);
        aWY += weightY(pl.x + 1.0, pl.y, left.w, data);
        aWY += weightY(pl.x - 1.0, pl.y - 1.0, right.x, data);
        aWY += weightY(pl.x - 2.0, pl.y - 1.0, right.y, data);
        aWY += weightY(pl.x - 2.0, pl.y, right.z, data);
        aWY += weightY(pl.x - 1.0, pl.y, right.w, data);

        float finalY = aWY.y / aWY.x;
        float maxY = max(max(left.y, left.z), max(right.x, right.w));
        float minY = min(min(left.y, left.z), min(right.x, right.w));
        float deltaY = clamp(pc.sharp * finalY, minY, maxY) - color.w;
        deltaY = clamp(deltaY, -23.0 / 255.0, 23.0 / 255.0);

        color.xyz = clamp(color.xyz + vec3(deltaY), 0.0, 1.0);
    }

    o = vec4(color.xyz, 1.0);
}
