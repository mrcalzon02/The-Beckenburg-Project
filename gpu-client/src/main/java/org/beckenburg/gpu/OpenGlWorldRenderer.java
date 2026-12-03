package org.beckenburg.gpu;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.BufferUtils;
import org.beckenburg.GpuWorldRenderer;
import org.beckenburg.GpuReadback;
import org.beckenburg.BeckenburgDiagnostics;
import org.beckenburg.GlbProps;
import org.beckenburg.CastleShelfLabels;
import org.beckenburg.LevelMaterials;
import org.beckenburg.RuntimeTextureMipPolicy;
import org.beckenburg.MaterialAtlas;
import org.beckenburg.MorrowFloorNormal;
import org.beckenburg.SiteNormalMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicLong;

/** Actual OpenGL 3.3 PSX scene rasterizer in the live Java 17 game.
 * Offscreen readback preserves existing Swing HUD and depth-tested ghost
 * sprites while migration of the UI to a GPU window is completed.
 */
public final class OpenGlWorldRenderer extends ApplicationAdapter implements GpuWorldRenderer {
 private final boolean packedReadback=!Boolean.getBoolean("beckenburg.gpu.packedReadback.disabled");
 private static final String VERTEX="""
 #version 330 core
 in vec3 a_position;
 in vec2 a_texCoord0;
 in vec3 a_lighting;
 uniform vec2 u_projection;
 uniform vec2 u_resolution;
 uniform int u_worldSpace;
 uniform vec3 u_cameraPosition;
 uniform vec2 u_cameraAngles;
 uniform float u_vertexSnap;
 out vec2 v_uv;
 noperspective out vec2 v_uvAffine;
 out vec3 v_light;
 out vec3 v_cameraPoint;
 void main(){
  vec3 cameraPoint=a_position;
  if(u_worldSpace!=0){
   vec3 offset=a_position-u_cameraPosition;
   float cy=cos(u_cameraAngles.x),sy=sin(u_cameraAngles.x);
   float cp=cos(u_cameraAngles.y),sp=sin(u_cameraAngles.y);
   float right=-offset.x*cy+offset.z*sy;
   float forward=offset.x*sy+offset.z*cy;
   cameraPoint=vec3(right,offset.y*cp-forward*sp,
                    offset.y*sp+forward*cp);
  }
  float zz=cameraPoint.z;
  vec4 clip=vec4(cameraPoint.x*u_projection.x,
   cameraPoint.y*u_projection.y,
   zz*((180.0+0.065)/(180.0-0.065))-2.0*180.0*0.065/(180.0-0.065),zz);
  if(u_vertexSnap>0.0&&zz>0.065){
   vec2 native=(clip.xy/clip.w*0.5+0.5)*u_resolution;
   native=floor(native/u_vertexSnap+0.5)*u_vertexSnap;
   clip.xy=(native/u_resolution*2.0-1.0)*clip.w;
  }
  gl_Position=clip;
  v_uv=a_texCoord0;
  v_uvAffine=a_texCoord0;
  v_light=a_lighting;
  v_cameraPoint=cameraPoint;
 }
 """;
 private static final String FRAGMENT="""
 #version 330 core
 in vec2 v_uv;
 noperspective in vec2 v_uvAffine;
 in vec3 v_light;
 in vec3 v_cameraPoint;
 uniform sampler2D u_texture;
 uniform float u_affineWarp;
 uniform int u_lampOn;
 uniform int u_flameLamp;
 uniform float u_lampIntensity;
 uniform float u_lampReach;
 uniform float u_lampWidth;
 uniform int u_fogEnabled;
 uniform vec3 u_fogColour;
 uniform vec2 u_fogRangeSquared;
 #ifdef SITE_FINISH_NORMAL
 uniform sampler2D u_siteNormal;
 uniform int u_siteNormalOn;
 uniform vec2 u_siteNormalWeights;
 #endif
 #ifdef MORROW_ENTRANCE_NORMAL
 uniform sampler2D u_floorNormal;
 uniform int u_floorNormalOn;
 uniform vec3 u_cameraPosition;
 uniform vec4 u_floorRect;
 #endif
 out vec4 fragColor;
 void main(){
  vec4 surface=texture(u_texture,mix(v_uv,v_uvAffine,u_affineWarp));
  if(surface.a<0.05)discard;
  // Eye-mounted flashlight: the depth-tested *visible* surface is the
  // first obstacle along each camera ray. No unoccluded wall-to-wall source
  // light is invented here; fixture and portable occlusion remain CPU-owned.
  float beam=0.0;
  if(u_lampOn!=0 && v_cameraPoint.z>0.065){
   float depthFalloff=max(0.0,1.0-v_cameraPoint.z/u_lampReach);
   float aim=length(v_cameraPoint.xy)/max(0.065,v_cameraPoint.z);
   float cone=u_flameLamp!=0?1.0:max(0.0,1.0-aim/u_lampWidth);
   beam=u_lampIntensity*depthFalloff*cone;
  }
  #ifdef SITE_FINISH_NORMAL
  if(u_siteNormalOn!=0){
   // Evaluate derivatives for the whole primitive, including the unlit edge of the beam.
   vec3 dx=dFdx(v_cameraPoint),dy=dFdy(v_cameraPoint);
   vec2 uvdx=dFdx(v_uv),uvdy=dFdy(v_uv);
   float determinant=uvdx.x*uvdy.y-uvdx.y*uvdy.x;
   vec3 winding=cross(dx,dy);
   if(beam>0.0&&abs(determinant)>1e-12&&dot(winding,winding)>1e-16){
    vec3 light=normalize(-v_cameraPoint);
    vec3 geometric=normalize(winding);
    if(dot(light,geometric)<0.0)geometric=-geometric;
    vec3 tangent=normalize((dx*uvdy.y-dy*uvdx.y)*sign(determinant));
    vec3 bitangent=(dy*uvdx.x-dx*uvdy.x)*sign(determinant);
    bitangent-=tangent*dot(tangent,bitangent);
    vec3 local=(textureGrad(u_siteNormal,v_uv,uvdx,uvdy).rgb*255.0-128.0)
        *vec3(u_siteNormalWeights.x,u_siteNormalWeights.x,u_siteNormalWeights.y);
    float localLength=dot(local,local);
    if(localLength>0.0&&dot(bitangent,bitangent)>1e-20){
     vec3 mapped=mat3(tangent,normalize(bitangent),geometric)*normalize(local);
     // Preserve the established flat-surface light level while adding directional relief.
     beam*=1.0+max(0.0,dot(mapped,light))-max(0.0,dot(geometric,light));
    }
   }
  }
  #endif
  #ifdef MORROW_ENTRANCE_NORMAL
  if(u_floorNormalOn!=0){
   // Derivatives stay in uniform control flow across the edge of the flashlight cone.
   vec2 normalDx=dFdx(v_uv);
   vec2 normalDy=dFdy(v_uv);
   if(beam>0.0){
    // U maps to +X, V maps to -Z, and the geometric up direction is +Y.
    vec3 toEye=vec3(u_cameraPosition.x-(u_floorRect.x+v_uv.x*u_floorRect.z),
     (u_floorRect.y-v_uv.y*u_floorRect.w)-u_cameraPosition.z,u_cameraPosition.y);
    float lengthSquared=dot(toEye,toEye);
    if(lengthSquared>0.0){
     vec3 lightDirection=toEye*inversesqrt(lengthSquared);
     vec3 surfaceNormal=normalize(textureGrad(u_floorNormal,v_uv,normalDx,normalDy).rgb*255.0-128.0);
     // Apply the mapped Lambert delta while preserving the existing flat-surface beam.
     beam*=1.0+max(0.0,dot(surfaceNormal,lightDirection))-max(0.0,lightDirection.z);
    }
   }
  }
  #endif
  vec3 lit=clamp(surface.rgb*(v_light+vec3(beam)),0.0,1.0);
  float fog=u_fogEnabled!=0?smoothstep(u_fogRangeSquared.x,u_fogRangeSquared.y,dot(v_cameraPoint,v_cameraPoint)):0.0;
  fragColor=vec4(mix(lit,u_fogColour,fog),surface.a);
 }
 """;
 private final AtomicReference<Frame> pending=new AtomicReference<>();
 private final AtomicLong supersededFrames=new AtomicLong();
 private volatile Result latest;
 private volatile boolean ready,closed;
 private volatile String description="OpenGL initialising";
 private final CompletableFuture<String> initialized=new CompletableFuture<>();
 private ShaderProgram shader;
 private FrameBuffer target;
 private int targetWidth,targetHeight;
 private ByteBuffer colorBytes;
 private FloatBuffer depthFloats;
 private final Map<Integer,Texture> textures=new HashMap<>();
 private final Map<Integer,Long> textureRevisions=new HashMap<>();
 private final boolean morrowFloorNormal=MorrowFloorNormal.enabled();
 private final boolean siteFinishNormals=SiteNormalMap.enabled();
 private Texture floorNormal;
 private final Map<Integer,Texture> siteNormalTextures=new HashMap<>();
 // Retain driver-side texture-unit 0 state only while consecutive batches
 // use the same immutable non-GLB material. All imported/dynamic displays
 // still take the original bind/update path; an opt-out supports driver A/B.
 private final boolean staticBindReuse=!Boolean.getBoolean("beckenburg.gpu.staticBindReuse.disabled");
 public record TextureBindStats(long frameId,int binds,int avoidedBinds){}
 private volatile TextureBindStats textureBindStats;
 public TextureBindStats textureBindStats(){return textureBindStats;}
 private int frameTextureBinds,frameAvoidedBinds;
 // Conservative A/B only: real runtime mip chains for immutable architectural
 // diffuse textures, never readouts, decals, imported glTF alpha or live CRTs.
 private final boolean staticWorldMipmaps=Boolean.getBoolean(RuntimeTextureMipPolicy.OPT_IN_PROPERTY);
 public record MipStats(long frameId,int builtChains,long extraRgbaBytesEstimate){}
 private volatile MipStats mipStats;
 private int frameMipChains;
 private long frameMipExtraBytesEstimate;
 public MipStats mipStats(){return mipStats;}
 public record TextureStats(long frameId,int uploads,long uploadedBytes){}
 private volatile TextureStats textureStats;
 private int frameTextureUploads;
 private long frameTextureBytes;
 public TextureStats textureStats(){return textureStats;}
 /** Positive resource IDs name independent persistent VBOs. Zero preserves
  * the historical per-material dynamic batch and byte-exact comparison. */
 private record MeshKey(int material,long resourceId){}
 private final Map<MeshKey,Mesh> meshes=new HashMap<>();
 private final Map<MeshKey,Integer> capacity=new HashMap<>();
 private final Map<MeshKey,float[]> uploadedVertices=new HashMap<>();
 private final Map<MeshKey,Long> uploadedRevisions=new HashMap<>();
 private final Map<MeshKey,Integer> uploadedCounts=new HashMap<>();
 private long uploadedSceneId=-1;
 /** Observed on GL worker after an actual completed frame, including copied bytes. */
 public record UploadStats(long sceneId,long frameId,int uploadedBatches,
     int reusedBatches,long uploadedBytes,long reusedBytes){}
 private volatile UploadStats uploadStats;
 public UploadStats uploadStats(){return uploadStats;}
 /** GL-worker wall time, not GPU hardware timestamp queries. */
 public record FrameTiming(long sceneId,long frameId,long drawIssueNs,
     long readbackAndCopyNs,long totalNs){}
 private volatile FrameTiming frameTiming;
 public FrameTiming frameTiming(){return frameTiming;}
 /** GL call-wall time includes synchronization and is not GPU timer-query time. */
 public record ReadbackDetail(long sceneId,long frameId,int width,int height,
      long colorBytes,long depthBytes,long colorSyncNs,long depthSyncNs,long cpuConversionNs){}
 private volatile ReadbackDetail readbackDetail;
 public ReadbackDetail readbackDetail(){return readbackDetail;}
 private long lastSlowReportNs;
 public CompletableFuture<String> initialization(){return initialized;}
 @Override public boolean ready(){return ready&&!closed;}
 @Override public Result latest(){return latest;}
 @Override public void submit(Frame frame){
  if(!ready())throw new IllegalStateException("OpenGL worker no longer active");
  Frame replaced=pending.getAndSet(Objects.requireNonNull(frame));
  if(replaced!=null)supersededFrames.incrementAndGet();
  Gdx.graphics.requestRendering();
 }
 @Override public String rendererDescription(){return description;}
 @Override public void create(){
  try{
   String fragment=morrowFloorNormal?FRAGMENT.replace("#version 330 core\n",
       "#version 330 core\n#define MORROW_ENTRANCE_NORMAL\n"):FRAGMENT;
   if(siteFinishNormals)fragment=fragment.replace("#version 330 core\n",
       "#version 330 core\n#define SITE_FINISH_NORMAL\n");
   shader=new ShaderProgram(VERTEX,fragment);
   if(!shader.isCompiled())throw new IllegalStateException("OpenGL shader compile: "+shader.getLog());
   description="OpenGL "+Gdx.gl.glGetString(GL20.GL_RENDERER)+" / "+
      Gdx.gl.glGetString(GL20.GL_VERSION);
   ready=true;initialized.complete(description);
   // No idle spinning: submit() explicitly wakes the OpenGL thread.
   Gdx.graphics.setContinuousRendering(false);
  }catch(Throwable error){
   closed=true;initialized.completeExceptionally(error);throw error;
  }
 }
 private void resizeTarget(int w,int h){
  if(w==targetWidth&&h==targetHeight&&target!=null)return;
  if(target!=null)target.dispose();
  target=new FrameBuffer(Pixmap.Format.RGBA8888,w,h,true);
  targetWidth=w;targetHeight=h;
  colorBytes=BufferUtils.newByteBuffer(w*h*4);
  // GL writes raw RGBA bytes; explicit byte order makes a packed load
  // independent of the host's native endianness.
  colorBytes.order(ByteOrder.BIG_ENDIAN);
  depthFloats=BufferUtils.newFloatBuffer(w*h);
 }
 private static int sample(int id,double u,double v){
  return id>=GlbProps.TEXTURE_BASE?GlbProps.sample(id,u,v):
   id>=LevelMaterials.BASE?LevelMaterials.sample(id,u,v):MaterialAtlas.sample(id,u,v);
 }
 Pixmap pixelsFor(int material){
  int width=GlbProps.textureWidth(material),height=GlbProps.textureHeight(material);
  Pixmap bitmap=new Pixmap(width,height,Pixmap.Format.RGBA8888);
  var pixels=bitmap.getPixels().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
  boolean imported=material>=GlbProps.TEXTURE_BASE&&material!=GlbProps.VAN_MAP_MATERIAL;
  // Static glTF colors and alpha share the source image, UVs and material factors.
  // Dynamic monitors can supply their RGB separately from the registered alpha.
  boolean staticImported=imported&&GlbProps.dynamicTextureRevision(material)<0;
  var sampler=staticImported?GlbProps.staticSampler(material):null;
  for(int y=0;y<height;y++)for(int x=0;x<width;x++){
   // Pixmap row zero is uploaded at GL v=0. The CPU sampler already owns
   // each material family's V convention: do not invert that convention twice.
   double u=(x+.5)/width,v=(y+.5)/height;
   int rgba;
   if(staticImported){
    rgba=Integer.rotateLeft(sampler!=null?sampler.argb(u,v):GlbProps.sampleRgba(material,u,v),8);
   }else{
    int rgb=material<0?0xffffff:sample(material,u,v);
    int alpha=imported?GlbProps.sampleAlpha(material,u,v):255;
    rgba=(rgb<<8)|alpha;
   }
   // Opaque source-over replaces the destination exactly. Preserve Pixmap's
   // own blending (including transparent RGB handling) for partial coverage.
   if((rgba&255)==255)pixels.put(y*width+x,rgba);
   else bitmap.drawPixel(x,y,rgba);
  }
  return bitmap;
 }
 private Texture texture(int material){
  Texture found=textures.get(material);
  long revision=found==null||textureRevisions.containsKey(material)?GlbProps.dynamicTextureRevision(material):-1;
  // The live site map changes from standby dimensions to its authored size.
  // Never draw an enlarged update into a smaller resident GL texture.
  if(found!=null&&revision>=0
      &&(found.getWidth()!=GlbProps.textureWidth(material)
          ||found.getHeight()!=GlbProps.textureHeight(material))){
   found.dispose();textures.remove(material);textureRevisions.remove(material);found=null;
  }
  if(found!=null&&revision>=0&&!Objects.equals(textureRevisions.get(material),revision)){
   // Live CRT/TV pixels are separately revisioned. Repeated draws of the
   // same pixels neither freeze the screen nor reallocate/upload a Pixmap.
   Pixmap update=pixelsFor(material);
   found.draw(update,0,0);frameTextureUploads++;frameTextureBytes+=4L*update.getWidth()*update.getHeight();update.dispose();
   textureRevisions.put(material,revision);
  }
  if(found!=null)return found;
  Pixmap bitmap=pixelsFor(material);
  // A full mip chain costs extra VRAM and startup work, so it is intentionally
  // opt-in until on-device aliasing, cold-upload and p99 frame traces pass.
  // Only immutable environment diffuse IDs qualify; never downsample
  // readable signage, camera displays or a glTF alpha/evidence material.
  boolean display=GlbProps.isVanDisplayMaterial(material);
  boolean label=CastleShelfLabels.isLabelMaterial(material);
  boolean bakedFloor=RuntimeTextureMipPolicy.bakedFloor(material);
  var sampler=GlbProps.staticSampler(material);
  boolean siteFinish=sampler!=null&&sampler.authoredSiteFinish;
  boolean mip=(bakedFloor||siteFinish||staticWorldMipmaps)&&RuntimeTextureMipPolicy.eligible(material,
      bitmap.getWidth(),bitmap.getHeight(),revision>=0,display||label);
  Texture image=new Texture(bitmap,mip);
  frameTextureUploads++;frameTextureBytes+=4L*bitmap.getWidth()*bitmap.getHeight();
  if(mip){
   frameMipChains++;
   frameMipExtraBytesEstimate+=RuntimeTextureMipPolicy.extraRgbaBytes(
       bitmap.getWidth(),bitmap.getHeight());
  }
  bitmap.dispose();
  // Preserve original near-field nearest sampling and readable text.
  // Far mip selection is nearest-level/nearest-texel (PSX-compatible baseline).
  Texture.TextureFilter filter=display||label
      ?Texture.TextureFilter.Linear:Texture.TextureFilter.Nearest;
  var minification=siteFinish?Texture.TextureFilter.MipMapLinearLinear:Texture.TextureFilter.MipMapNearestNearest;
  image.setFilter(mip?minification:filter,filter);
  var wrap=display||bakedFloor?Texture.TextureWrap.ClampToEdge:Texture.TextureWrap.Repeat;
  image.setWrap(siteFinish?worldTextureWrap(sampler.wrapS()):wrap,siteFinish?worldTextureWrap(sampler.wrapT()):wrap);
  textures.put(material,image);if(revision>=0)textureRevisions.put(material,revision);return image;
 }
 private static Texture.TextureWrap worldTextureWrap(int mode){
  return switch(mode){
   case 33071 -> Texture.TextureWrap.ClampToEdge;
   case 33648 -> Texture.TextureWrap.MirroredRepeat;
   default -> Texture.TextureWrap.Repeat;
  };
 }
 private Texture floorNormalTexture(){
  if(floorNormal!=null)return floorNormal;
  int width=MorrowFloorNormal.WIDTH,height=MorrowFloorNormal.HEIGHT;
  var bitmap=new Pixmap(width,height,Pixmap.Format.RGBA8888);
  try{
   var pixels=bitmap.getPixels().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
   for(int y=0;y<height;y++)for(int x=0;x<width;x++)
    pixels.put(y*width+x,(MorrowFloorNormal.uploadRgb(x,y)<<8)|255);
   floorNormal=new Texture(bitmap,true);
   floorNormal.setFilter(Texture.TextureFilter.MipMapNearestNearest,Texture.TextureFilter.Nearest);
   floorNormal.setWrap(Texture.TextureWrap.ClampToEdge,Texture.TextureWrap.ClampToEdge);
   frameTextureUploads++;frameTextureBytes+=4L*width*height;
   frameMipChains++;frameMipExtraBytesEstimate+=RuntimeTextureMipPolicy.extraRgbaBytes(width,height);
   return floorNormal;
  }finally{bitmap.dispose();}
 }
 private Texture siteNormalTexture(int material,SiteNormalMap normal){
  var present=siteNormalTextures.get(material);
  if(present!=null)return present;
  int width=normal.width(),height=normal.height();
  var bitmap=new Pixmap(width,height,Pixmap.Format.RGBA8888);
  try{
   var output=bitmap.getPixels().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
   var pixels=normal.pixels();
   for(int y=0;y<height;y++)for(int x=0;x<width;x++)
    output.put(y*width+x,(pixels.uploadRgb(x,y)<<8)|255);
   var texture=new Texture(bitmap,true);
   texture.setFilter(Texture.TextureFilter.MipMapLinearLinear,Texture.TextureFilter.Linear);
   texture.setWrap(worldTextureWrap(normal.wrapS()),worldTextureWrap(normal.wrapT()));
   frameTextureUploads++;frameTextureBytes+=4L*width*height;
   frameMipChains++;frameMipExtraBytesEstimate+=RuntimeTextureMipPolicy.extraRgbaBytes(width,height);
   siteNormalTextures.put(material,texture);
   return texture;
  }finally{bitmap.dispose();}
 }
 private Mesh mesh(MeshKey key,int vertices){
  Mesh existing=meshes.get(key);
  if(existing!=null&&capacity.get(key)>=vertices)return existing;
  if(existing!=null)existing.dispose();
  uploadedVertices.remove(key);
  uploadedRevisions.remove(key);
  uploadedCounts.remove(key);
  int size=1;while(size<vertices)size*=2;
  Mesh created=new Mesh(false,size,0,
   new VertexAttribute(VertexAttributes.Usage.Position,3,"a_position"),
   new VertexAttribute(VertexAttributes.Usage.TextureCoordinates,2,"a_texCoord0"),
   new VertexAttribute(VertexAttributes.Usage.Generic,3,"a_lighting"));
  meshes.put(key,created);capacity.put(key,size);return created;
 }
 private void draw(Frame frame){
  long started=System.nanoTime();
  boolean firstFrameForScene=uploadedSceneId!=frame.sceneId();
  if(firstFrameForScene){
   // A new scene must never reuse prior scene IDs or retain orphaned VBOs.
   // All OpenGL deletion occurs on the owning render worker.
   uploadedSceneId=frame.sceneId();
   for(Mesh resident:meshes.values())resident.dispose();
   meshes.clear();capacity.clear();uploadedVertices.clear();
   uploadedRevisions.clear();uploadedCounts.clear();
   var activeMaterials=new java.util.HashSet<Integer>();
   for(var surface:frame.surfaces()) activeMaterials.add(surface.material());
   var residentTextures=textures.entrySet().iterator();
   while(residentTextures.hasNext()){
    var entry=residentTextures.next();
    if(!activeMaterials.contains(entry.getKey())&&RuntimeTextureMipPolicy.authoredSiteFinish(entry.getKey())){
     entry.getValue().dispose();
     residentTextures.remove();
    }
   }
   siteNormalTextures.entrySet().removeIf(entry->{
    if(activeMaterials.contains(entry.getKey()))return false;
    entry.getValue().dispose();
    return true;
   });
  }
  long frameUploadBytes=0,frameReusedBytes=0;
  frameTextureUploads=0;frameTextureBytes=0;
  frameMipChains=0;frameMipExtraBytesEstimate=0;
  frameTextureBinds=0;frameAvoidedBinds=0;
  int frameUploadedBatches=0,frameReusedBatches=0;
  resizeTarget(frame.width(),frame.height());
  target.begin();
  Gdx.gl.glViewport(0,0,targetWidth,targetHeight);
  Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
  Gdx.gl.glDepthFunc(GL20.GL_LESS);
  Gdx.gl.glDepthMask(true);
  Gdx.gl.glDisable(GL20.GL_CULL_FACE);
  Gdx.gl.glDisable(GL20.GL_BLEND);
  Gdx.gl.glClearColor(0,0,0,0);
  Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT|GL20.GL_DEPTH_BUFFER_BIT);
  shader.bind();
  // Beckenburg's camera-space focal lens, exactly matched to the CPU FOV.
  // SceneRenderer's native projection is 320x200 at focal=153.
  float focal=frame.focal();
  shader.setUniformf("u_projection",
    2*focal/targetWidth,2*focal/targetHeight);
  shader.setUniformf("u_resolution",(float)targetWidth,(float)targetHeight);
  shader.setUniformi("u_worldSpace",frame.worldSpace()?1:0);
  shader.setUniformf("u_cameraPosition",frame.cameraX(),frame.cameraY(),frame.cameraZ());
  shader.setUniformf("u_cameraAngles",frame.yaw(),frame.pitch());
  shader.setUniformf("u_vertexSnap",frame.vertexSnap());
  shader.setUniformf("u_affineWarp",frame.affineWarp());
  shader.setUniformi("u_texture",0);
  if(morrowFloorNormal){
   shader.setUniformi("u_floorNormal",1);
   shader.setUniformf("u_floorRect",MorrowFloorNormal.WEST,MorrowFloorNormal.SOUTH,
       MorrowFloorNormal.SPAN_X,MorrowFloorNormal.SPAN_Z);
  }
  if(siteFinishNormals)shader.setUniformi("u_siteNormal",2);
  shader.setUniformi("u_lampOn",frame.lampOn()?1:0);
  shader.setUniformi("u_flameLamp",frame.flameLamp()?1:0);
  shader.setUniformf("u_lampIntensity",frame.lampIntensity());
  shader.setUniformf("u_lampReach",frame.lampReach());
  shader.setUniformf("u_lampWidth",frame.lampWidth());
  var fog=frame.atmosphere();shader.setUniformi("u_fogEnabled",fog==null?0:1);
  int fogRgb=fog==null?0:fog.fogRgb();
  shader.setUniformf("u_fogColour",((fogRgb>>>16)&255)/255f,((fogRgb>>>8)&255)/255f,(fogRgb&255)/255f);
  shader.setUniformf("u_fogRangeSquared",fog==null?36:fog.clearMetres()*fog.clearMetres(),fog==null?576:fog.opaqueMetres()*fog.opaqueMetres());
  int lastSurfaceMode=-1,lastBoundMaterial=Integer.MIN_VALUE;
  int lastNormalMode=-1;
  int lastSiteNormal=-2;
  boolean normalBound=false;
  for(Surface surface:frame.surfaces()){
   int vertexCount=surface.vertexCount();
   if(vertexCount==0)continue;
   // Keep metre-aligned floor marks continuous across the original triangles.
   boolean display=surface.material()>=GlbProps.TEXTURE_BASE&&GlbProps.isVanDisplayMaterial(surface.material());
   var sampler=GlbProps.staticSampler(surface.material());
   boolean registeredUv=RuntimeTextureMipPolicy.bakedFloor(surface.material())
       ||sampler!=null&&sampler.authoredSiteFinish;
   int surfaceMode=display?2:registeredUv?1:0;
   if(surfaceMode!=lastSurfaceMode){
    shader.setUniformf("u_vertexSnap",surfaceMode==2?0f:frame.vertexSnap());
    shader.setUniformf("u_affineWarp",surfaceMode==0?frame.affineWarp():0f);
    lastSurfaceMode=surfaceMode;
   }
   if(morrowFloorNormal){
    int normalMode=frame.lampOn()&&RuntimeTextureMipPolicy.morrowFloor(surface.material())?1:0;
    if(normalMode!=lastNormalMode){
     shader.setUniformi("u_floorNormalOn",normalMode);
     lastNormalMode=normalMode;
     if(normalMode!=0&&!normalBound){
      floorNormalTexture().bind(1);
      Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
      normalBound=true;
     }
    }
   }
   if(siteFinishNormals){
    var normal=frame.lampOn()&&sampler!=null?sampler.normalMap:null;
    int siteNormal=normal==null?-1:surface.material();
    if(siteNormal!=lastSiteNormal){
     shader.setUniformi("u_siteNormalOn",normal==null?0:1);
     if(normal!=null){
      shader.setUniformf("u_siteNormalWeights",(float)normal.xyWeight(),(float)normal.zWeight());
      siteNormalTexture(siteNormal,normal).bind(2);
      frameTextureBinds++;
      Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
     }
     lastSiteNormal=siteNormal;
    }
   }
   MeshKey key=new MeshKey(surface.material(),surface.resourceId());
   boolean resident=surface.resourceId()>0;
   boolean drawOnly=resident&&surface.vertices().length==0;
   Mesh draw=drawOnly?meshes.get(key):mesh(key,vertexCount);
   long bytes=(long)vertexCount*8*Float.BYTES;
   boolean sameRevision=resident
       &&Objects.equals(uploadedRevisions.get(key),surface.revision())
       &&Objects.equals(uploadedCounts.get(key),vertexCount);
   if(drawOnly){
    if(draw==null||!sameRevision)
     throw new IllegalStateException("Unknown/stale resident GPU mesh "+
         surface.resourceId()+" revision="+surface.revision()+
         " scene="+frame.sceneId());
    frameReusedBytes+=bytes;frameReusedBatches++;
   }else if(resident&&sameRevision){
    // Caller owns an immutable resource revision: no Arrays.equals walk or GL
    // upload when this exact mesh/revision has already been prepared.
    frameReusedBytes+=bytes;frameReusedBatches++;
   }else{
    float[] incoming=surface.vertices();
    float[] retained=resident?null:uploadedVertices.get(key);
    if(!resident&&retained!=null&&Arrays.equals(retained,incoming)){
     frameReusedBytes+=bytes;frameReusedBatches++;
    }else{
     draw.setVertices(incoming);
     if(resident){
      uploadedRevisions.put(key,surface.revision());
      uploadedCounts.put(key,vertexCount);
     }else{
      // Dynamic legacy batches must retain exact content equality:
      // flashlight uniforms are independent, authored lighting is not.
      uploadedVertices.put(key,Arrays.copyOf(incoming,incoming.length));
     }
     frameUploadBytes+=bytes;frameUploadedBatches++;
    }
   }
   int material=surface.material();
   if(staticBindReuse&&material<GlbProps.TEXTURE_BASE&&material==lastBoundMaterial){
    // Vertex buffer uploads and shader uniforms do not change texture unit 0.
    // Avoid a redundant driver bind; never skip imported or live materials.
    frameAvoidedBinds++;
   }else{
    texture(material).bind(0);
    frameTextureBinds++;
   }
   lastBoundMaterial=material;
   draw.render(shader,GL20.GL_TRIANGLES,0,vertexCount);
  }
  // glReadPixels itself synchronizes the requested framebuffer transfers.
  // glFinish beforehand stalls the entire graphics queue for no benefit.
  long rasterReady=System.nanoTime();
  colorBytes.clear();depthFloats.clear();
  long colorReadStart=System.nanoTime();
  Gdx.gl.glReadPixels(0,0,targetWidth,targetHeight,
    GL20.GL_RGBA,GL20.GL_UNSIGNED_BYTE,colorBytes);
  long colorReadEnd=System.nanoTime();
  Gdx.gl.glReadPixels(0,0,targetWidth,targetHeight,
    GL20.GL_DEPTH_COMPONENT,GL20.GL_FLOAT,depthFloats);
  long depthReadEnd=System.nanoTime();
  int[] argb=new int[targetWidth*targetHeight];
  float[] depth=new float[argb.length];
  GpuReadback.copy(colorBytes,depthFloats,targetWidth,targetHeight,argb,depth,packedReadback);
  long conversionEnd=System.nanoTime();
  readbackDetail=new ReadbackDetail(frame.sceneId(),frame.frameId(),targetWidth,targetHeight,
      (long)argb.length*4,(long)argb.length*Float.BYTES,colorReadEnd-colorReadStart,
      depthReadEnd-colorReadEnd,conversionEnd-depthReadEnd);
  target.end();
  uploadStats=new UploadStats(frame.sceneId(),frame.frameId(),
      frameUploadedBatches,frameReusedBatches,
      frameUploadBytes,frameReusedBytes);
  textureStats=new TextureStats(frame.frameId(),frameTextureUploads,frameTextureBytes);
  textureBindStats=new TextureBindStats(frame.frameId(),frameTextureBinds,frameAvoidedBinds);
  mipStats=new MipStats(frame.frameId(),frameMipChains,frameMipExtraBytesEstimate);
  long finished=System.nanoTime();
  frameTiming=new FrameTiming(frame.sceneId(),frame.frameId(),
      rasterReady-started,finished-rasterReady,finished-started);
  latest=new Result(frame.sceneId(),frame.frameId(),targetWidth,targetHeight,argb,depth);
  if(firstFrameForScene){
   // Grounded Stage 3 measurement, emitted only after the real GL worker has
   // processed a new scene. CPU submission counters are NOT GPU uploads.
   // These are actual Mesh.setVertices/texture uploads, but GL wall time
   // (including synchronous readback) is not a GPU timer-query result.
   BeckenburgDiagnostics.record("GPU SCENE FIRST FRAME scene="+frame.sceneId()
      +" frame="+frame.frameId()
      +" surface_batches="+frame.surfaces().size()
      +" vbo_uploaded_batches="+frameUploadedBatches
      +" vbo_uploaded_bytes="+frameUploadBytes
      +" vbo_reused_batches="+frameReusedBatches
      +" vbo_reused_bytes="+frameReusedBytes
      +" textures_uploaded="+frameTextureUploads
      +" texture_uploaded_bytes="+frameTextureBytes
      +" texture_binds="+frameTextureBinds
      +" texture_bind_reuse="+frameAvoidedBinds
      +" static_world_mip_opt_in="+staticWorldMipmaps
      +" mip_chain_builds="+frameMipChains
      +" mip_extra_rgba_bytes_estimate="+frameMipExtraBytesEstimate
      +" gl_worker_ms="+(finished-started)/1_000_000.0
      +" readback_ms="+(finished-rasterReady)/1_000_000.0
      +" measurement=gl_worker_not_gpu_timestamp");
  }
  if(finished-started>200_000_000L&&finished-lastSlowReportNs>5_000_000_000L){
   lastSlowReportNs=finished;
   BeckenburgDiagnostics.record("GPU FRAME SLOW id="+frame.frameId()+
      " surfaces="+frame.surfaces().size()+
      " target="+targetWidth+"x"+targetHeight+
      " raster_ms="+(rasterReady-started)/1_000_000+
      " readback_ms="+(finished-rasterReady)/1_000_000+
      " uploaded_batches="+frameUploadedBatches+
      " reused_batches="+frameReusedBatches+
      " uploaded_bytes="+frameUploadBytes+
      " reuse_saved_bytes="+frameReusedBytes+
      " superseded="+supersededFrames.get());
  }
 }
 @Override public void render(){
  Frame frame=pending.getAndSet(null);
  if(frame==null||closed)return;
  try{draw(frame);}catch(Throwable error){
   closed=true;ready=false;description="GPU render FAILED: "+error;
   BeckenburgDiagnostics.fail("GPU world framebuffer rendering",error);
  }
 }
 @Override public void dispose(){
  closed=true;ready=false;
  uploadedVertices.clear();uploadedRevisions.clear();uploadedCounts.clear();
  for(Mesh mesh:meshes.values())mesh.dispose();
  for(Texture texture:textures.values())texture.dispose();
  for(Texture texture:siteNormalTextures.values())texture.dispose();
  siteNormalTextures.clear();
  if(floorNormal!=null)floorNormal.dispose();
  textureRevisions.clear();
  if(target!=null)target.dispose();
  if(shader!=null)shader.dispose();
 }
}
