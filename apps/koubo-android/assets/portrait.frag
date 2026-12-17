#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 uv;
uniform samplerExternalOES feed;
uniform sampler2D backdrop;
uniform sampler2D alphaMap;
uniform mat4 transform;
uniform vec2 stepSize, crop;
uniform int rotation, grade, scene, mirror, raw;
uniform float beauty, light, amount;
vec3 source(vec2 p) {
  p = (p-0.5)*crop+0.5;
  if (mirror == 1) p.x = 1.0-p.x;
  if (rotation == 90) p = vec2(p.y,1.0-p.x);
  if (rotation == 180) p = 1.0-p;
  if (rotation == 270) p = vec2(1.0-p.y,p.x);
  return texture2D(feed,(transform*vec4(p.x,1.0-p.y,0.,1.)).xy).rgb;
}
vec3 tone(vec3 c){
  float l = dot(c,vec3(.299,.587,.114));
  vec3 r=c;
  if(grade==1) r=c*vec3(1.09,1.01,.91)+vec3(.025,.012,0.);
  if(grade==2) r=c*vec3(.91,1.02,1.1)+vec3(.0,.015,.02);
  if(grade==3) r=mix(vec3(l),c,1.24)*1.09-.035;
  if(grade==4) r=vec3(smoothstep(.025,.97,l));
  if(grade==5) r=(c*.83+vec3(.102,.074,.068))*vec3(1.06,1.,.9);
  return mix(c,clamp(r,0.,1.),amount);
}
void main(){
  if(raw==1){ gl_FragColor=vec4(source(uv),1.);return; }
  vec2 p=vec2(uv.x,1.-uv.y);
  vec3 c=source(p);
  float l=dot(c,vec3(.299,.587,.114));
  float cr=(c.r-l)*.713+.5,cb=(c.b-l)*.564+.5;
  float skin=smoothstep(.50,.56,cr)*(1.-smoothstep(.65,.72,cr))
             *smoothstep(.25,.34,cb)*(1.-smoothstep(.49,.54,cb))*smoothstep(.08,.25,l);
  if(beauty>0. && skin>0.01){
    vec3 sum=c;
    float total=1.;
    for(int k=0;k<8;k++){
      float a=float(k)*.78539816;
      vec3 s=source(p+stepSize*vec2(cos(a),sin(a))*(1.6+mod(float(k),2.)*1.7));
      float w=1.-smoothstep(.065,.24,length(c-s));
      sum+=w*s;total+=w;
    }
    c=mix(c,sum/total,beauty*skin);
  }
  c+=light*(.09+.16*skin)*c*(1.-c)*3.;
  if(scene!=0){
    float person=smoothstep(.21,.82,texture2D(alphaMap,p).r);
    vec3 bg;
    if(scene==1){
      bg=vec3(0.);
      for(int i=0;i<18;i++){
        float ang=float(i)*2.399963;
        bg+=source(clamp(p+stepSize*vec2(cos(ang),sin(ang))*sqrt(float(i)+.5)*4.2,0.,1.));
      }
      bg/=18.;
    } else if(scene==2) bg=mix(vec3(.08,.16,.24),vec3(.20,.46,.48),1.-p.y);
    else if(scene==3) bg=mix(vec3(.94,.85,.73),vec3(.68,.49,.39),p.y);
    else bg=texture2D(backdrop,p).rgb;
    c=mix(bg,c,person);
  }
  gl_FragColor=vec4(tone(c),1.);
}
