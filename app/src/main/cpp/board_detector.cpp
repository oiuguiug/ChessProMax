#include <jni.h>
#include <cstdlib>
#include <cmath>
#include <vector>
#include <algorithm>
#include "sha256.h"
static inline int lum(int c){ return (((c>>16)&255)*77 + ((c>>8)&255)*150 + (c&255)*29) >> 8; }
extern "C" JNIEXPORT jintArray JNICALL
Java_com_alpha_chesspromax_NativeBridge_detectBoard(JNIEnv* env, jclass, jintArray px, jint w, jint h, jint minSize){
    jintArray out = env->NewIntArray(5);
    std::vector<int> p((size_t)w*h);
    env->GetIntArrayRegion(px,0,w*h,p.data());
    std::vector<int> L((size_t)w*h);
    for(size_t i=0;i<p.size();i++) L[i]=lum(p[i]);
    auto cellMean=[&](int x,int y,int s,int c,int r)->float{
        int cs=s/8; int cx=x + c*cs + cs/2; int cy=y + r*cs + cs/2;
        int rad=std::max(1,cs/6); float sum=0; int cnt=0;
        for(int yy=cy-rad; yy<=cy+rad; yy++) for(int xx=cx-rad; xx<=cx+rad; xx++){
            if(xx<0||yy<0||xx>=w||yy>=h) continue; sum+=L[(size_t)yy*w+xx]; cnt++;
        }
        return cnt? sum/cnt : 0.f;
    };
    float best=-1; int bx=0,by=0,bs=0;
    int maxS=std::min(w,h); int startS=std::max((int)minSize, maxS/3);
    for(int s=startS; s<=maxS; s+=std::max(8,s/14)){
        int step=std::max(6,s/14);
        for(int y=0;y+s<=h;y+=step) for(int x=0;x+s<=w;x+=step){
            float a[8][8];
            for(int r=0;r<8;r++) for(int c=0;c<8;c++) a[r][c]=cellMean(x,y,s,c,r);
            float e=0,o=0;
            for(int r=0;r<8;r++) for(int c=0;c<8;c++){ if((r+c)%2==0) e+=a[r][c]; else o+=a[r][c]; }
            e/=32.f; o/=32.f;
            float contrast=std::fabs(e-o)/255.f;
            if(contrast<0.10f) continue;
            float good=0;
            for(int r=0;r<8;r++) for(int c=0;c<8;c++){
                float expct=((r+c)%2==0)? e:o;
                if(std::fabs(a[r][c]-expct) < std::max(18.f, std::fabs(e-o)*0.45f)) good+=1;
            }
            float frac=good/64.f;
            float edge=0;
            for(int r=0;r<8;r++) for(int c=0;c<7;c++) edge += std::fabs(a[r][c]-a[r][c+1]);
            for(int c=0;c<8;c++) for(int r=0;r<7;r++) edge += std::fabs(a[r][c]-a[r+1][c]);
            edge /= (112.f*255.f);
            float score=frac*0.75f + contrast*0.15f + edge*0.35f;
            if(score>best){ best=score; bx=x; by=y; bs=s; }
        }
    }
    int res[5]={bx,by,bs,(int)(best*1000),0};
    env->SetIntArrayRegion(out,0,5,res);
    return out;
}
extern "C" JNIEXPORT jintArray JNICALL
Java_com_alpha_chesspromax_NativeBridge_sampleBoard(JNIEnv* env, jclass, jintArray px, jint w, jint h, jint left, jint top, jint size){
    jintArray out=env->NewIntArray(192);
    std::vector<int> p((size_t)w*h); env->GetIntArrayRegion(px,0,w*h,p.data());
    int cell=size/8; int res[192];
    for(int r=0;r<8;r++) for(int c=0;c<8;c++){
        int cx=left+c*cell+cell/2, cy=top+r*cell+cell/2;
        int rad=std::max(1,cell/5);
        long sr=0,sg=0,sb=0; int n=0;
        for(int y=cy-rad;y<=cy+rad;y++) for(int x=cx-rad;x<=cx+rad;x++){
            if(x<0||y<0||x>=w||y>=h) continue; int v=p[(size_t)y*w+x];
            sr+=(v>>16)&255; sg+=(v>>8)&255; sb+=v&255; n++;
        }
        int idx=(r*8+c)*3;
        res[idx]= n?(int)(sr/n):0; res[idx+1]= n?(int)(sg/n):0; res[idx+2]= n?(int)(sb/n):0;
    }
    env->SetIntArrayRegion(out,0,192,res);
    return out;
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_alpha_chesspromax_NativeBridge_sha256Hex(JNIEnv* env, jclass, jbyteArray data){
    jsize len=env->GetArrayLength(data);
    std::vector<unsigned char> buf((size_t)len);
    env->GetByteArrayRegion(data,0,len,(jbyte*)buf.data());
    char hex[65]; sha256_hex(buf.data(),(size_t)len,hex);
    return env->NewStringUTF(hex);
}
