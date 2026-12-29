package nexus.client;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.FloatBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/** Une image de l'autre monde, prise de la bonne place, et le cadre où on la voit : chaque point du cadre montre le même point de l'image. */
final class Glace {
    private int image, copie, larg, haut, prog, vao, vbo; private int uM, uC, uT; private final FloatBuffer b = BufferUtils.createFloatBuffer(2048), m = BufferUtils.createFloatBuffer(16);
    /** Garde ce qui vient d'être dessiné. */
    void prendre(RenderTarget de) {
        if (image == 0 || larg != de.width || haut != de.height) { effacer(); larg = de.width; haut = de.height; image = glGenTextures(); GlStateManager._bindTexture(image); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, larg, haut, 0, GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null); GlStateManager._bindTexture(0);
            copie = glGenFramebuffers(); GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, copie); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0); }
        GlStateManager._disableScissorTest(); GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, de.frameBufferId); GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copie); GlStateManager._glBlitFrameBuffer(0, 0, larg, haut, 0, 0, larg, haut, GL_COLOR_BUFFER_BIT, GL_NEAREST); de.bindWrite(true);
    }
    /** `c` : contour (x, y) dans le plan du cadre, `tr` : ses triangles s'il n'est pas convexe ; `p` : son pied vu de l'œil ; lacet en radians. `voile` : une teinte unie à la place de l'image. */
    void poser(Matrix4f vp, Vec3 p, double lacet, float[] c, int[] tr, float milieu, float bord, boolean voile) {
        if (image == 0 && !voile || c.length > 512) return; if (prog == 0) preparer(); int n = c.length / 2; float co = (float) java.lang.Math.cos(lacet), si = (float) java.lang.Math.sin(lacet);
        int prog0 = glGetInteger(GL_CURRENT_PROGRAM), vao0 = glGetInteger(GL_VERTEX_ARRAY_BINDING), vbo0 = glGetInteger(GL_ARRAY_BUFFER_BINDING); boolean coupe = glIsEnabled(GL_CULL_FACE), fond = glIsEnabled(GL_DEPTH_TEST), mele = glIsEnabled(GL_BLEND), masque = glGetBoolean(GL_DEPTH_WRITEMASK); int ordre = glGetInteger(GL_DEPTH_FUNC); boolean serre = glIsEnabled(GL32C.GL_DEPTH_CLAMP);
        glUseProgram(prog); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); glDisable(GL_CULL_FACE); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(true); glDisable(GL_BLEND); glEnable(GL32C.GL_DEPTH_CLAMP); vp.get(m); glUniformMatrix4fv(uM, false, m); int unite = glGetInteger(GL_ACTIVE_TEXTURE); RenderSystem.activeTexture(GL_TEXTURE0); int avant = glGetInteger(GL_TEXTURE_BINDING_2D); GlStateManager._bindTexture(image); glUniform1i(uT, 0);
        for (int tour = bord > 0 ? 0 : 1; tour < 2; tour++) { // d'abord un liseré, un rien derrière, puis l'image
            b.clear(); float k = tour == 0 ? 1 + bord : 1; int[] t = tr; int v = t == null ? (n - 2) * 3 : t.length; if (v * 3 > b.capacity()) break;
            for (int i = 0; i < v; i++) { int a = t != null ? t[i] : i % 3 == 0 ? 0 : i / 3 + i % 3; float x = c[a * 2] * k, y = (c[a * 2 + 1] - milieu) * k + milieu; b.put((float) p.x + x * co).put((float) p.y + y).put((float) p.z + x * si); }
            b.flip(); glBufferData(GL_ARRAY_BUFFER, b, GL_STREAM_DRAW); if (tour == 0) { glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(1, 4); glUniform4f(uC, .55f, .85f, .45f, 1); } else if (voile) glUniform4f(uC, .09f, .14f, .22f, 1); else glUniform4f(uC, 0, 0, 0, 0); glDrawArrays(GL_TRIANGLES, 0, v); if (tour == 0) { glPolygonOffset(0, 0); glDisable(GL_POLYGON_OFFSET_FILL); }
        }
        GlStateManager._bindTexture(avant); RenderSystem.activeTexture(unite); if (coupe) glEnable(GL_CULL_FACE); if (!fond) glDisable(GL_DEPTH_TEST); if (mele) glEnable(GL_BLEND); glDepthMask(masque); glDepthFunc(ordre); if (!serre) glDisable(GL32C.GL_DEPTH_CLAMP); glBindBuffer(GL_ARRAY_BUFFER, vbo0); glBindVertexArray(vao0); glUseProgram(prog0);
    }
    private void preparer() {
        prog = glCreateProgram(); String[] s = {"#version 330 core\nlayout(location=0) in vec3 p; uniform mat4 m; void main(){ gl_Position = m * vec4(p, 1.); }", "#version 330 core\nuniform sampler2D t; uniform vec4 c; out vec4 o; void main(){ o = c.a > 0. ? c : vec4(texelFetch(t, ivec2(gl_FragCoord.xy), 0).rgb, 1.); }"};
        for (int i = 0; i < 2; i++) { int x = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(x, s[i]); glCompileShader(x); if (glGetShaderi(x, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(glGetShaderInfoLog(x)); glAttachShader(prog, x); glDeleteShader(x); } glLinkProgram(prog); uM = glGetUniformLocation(prog, "m"); uC = glGetUniformLocation(prog, "c"); uT = glGetUniformLocation(prog, "t");
        vao = glGenVertexArrays(); vbo = glGenBuffers(); int v0 = glGetInteger(GL_VERTEX_ARRAY_BINDING), b0 = glGetInteger(GL_ARRAY_BUFFER_BINDING); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo); glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0); glEnableVertexAttribArray(0); glBindVertexArray(v0); glBindBuffer(GL_ARRAY_BUFFER, b0);
    }
    void effacer() { if (image != 0) { GlStateManager._deleteTexture(image); GlStateManager._glDeleteFramebuffers(copie); image = copie = 0; } }
}
