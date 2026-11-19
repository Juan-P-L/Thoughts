// Test-only bounded x86_64 seccomp prototype. Never linked into an app APK.
#include <jni.h>
#include <linux/audit.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <sys/prctl.h>
#include <sys/syscall.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <arpa/inet.h>
#include <netdb.h>
#include <dirent.h>
#include <fcntl.h>
#include <pthread.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <errno.h>

#define MAX_FDS 64
#define MAX_FILTER 2048
static struct sock_filter filter[MAX_FILTER];
static unsigned count;
static int blocked[MAX_FDS], blocked_n, protected[MAX_FDS], protected_n;
static int inherited_fd=-1;
static pthread_t worker;
static pthread_mutex_t worker_lock=PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t worker_signal=PTHREAD_COND_INITIALIZER;
static int worker_mode;
static void instruction(unsigned short code,unsigned char jt,unsigned char jf,unsigned k) {
  if(count>=MAX_FILTER) abort();
  filter[count++]=(struct sock_filter){code,jt,jf,k};
}
static void load_nr(void) { instruction(BPF_LD|BPF_W|BPF_ABS,0,0,offsetof(struct seccomp_data,nr)); }
static void deny_action(void) { instruction(BPF_RET|BPF_K,0,0,SECCOMP_RET_KILL_PROCESS); }
static void deny(int nr) { load_nr(); instruction(BPF_JMP|BPF_JEQ|BPF_K,0,1,nr);deny_action(); }
static void deny_fds(int nr,int arg,const int* fds,int n) {
  if(!n)return;
  load_nr();instruction(BPF_JMP|BPF_JEQ|BPF_K,0,1+2*n,nr);
  instruction(BPF_LD|BPF_W|BPF_ABS,0,0,offsetof(struct seccomp_data,args)+8*arg);
  for(int i=0;i<n;i++){instruction(BPF_JMP|BPF_JEQ|BPF_K,0,1,fds[i]);deny_action();}
}
static void* worker_main(void* ignored) {
  (void)ignored;
  pthread_mutex_lock(&worker_lock);
  while(!worker_mode)pthread_cond_wait(&worker_signal,&worker_lock);
  int mode=worker_mode;
  pthread_mutex_unlock(&worker_lock);
  if(mode==1)socket(AF_INET,SOCK_STREAM,0);
  return NULL;
}
JNIEXPORT jint JNICALL Java_com_thoughts_app_offline_NativeNetworkGuard_prepare(JNIEnv* e,jobject self) {
  (void)e;(void)self;
  inherited_fd=socket(AF_INET,SOCK_DGRAM|SOCK_CLOEXEC,0);
  if(inherited_fd<0)return -errno;
  return pthread_create(&worker,NULL,worker_main,NULL);
}
JNIEXPORT jstring JNICALL Java_com_thoughts_app_offline_NativeNetworkGuard_install(JNIEnv* e,jobject self) {
  (void)self;
#if !defined(__x86_64__)
#error This bounded guard has only been audited for x86_64.
#endif
  char summary[3072]="abi=x86_64";
  DIR* directory=opendir("/proc/self/fd");
  if(!directory)return (*e)->NewStringUTF(e,"ERROR fd inventory");
  struct dirent* item;
  while((item=readdir(directory))) {
    if(item->d_name[0]=='.')continue;
    int fd=atoi(item->d_name),domain=0; socklen_t size=sizeof(domain);
    if(getsockopt(fd,SOL_SOCKET,SO_DOMAIN,&domain,&size))continue;
    if(protected_n>=MAX_FDS||blocked_n>=MAX_FDS){closedir(directory);return (*e)->NewStringUTF(e,"ERROR too many sockets");}
    struct sockaddr_un peer={0};socklen_t peer_size=sizeof(peer);
    int local_log=domain==AF_UNIX && getpeername(fd,(struct sockaddr*)&peer,&peer_size)==0 &&
      peer_size>offsetof(struct sockaddr_un,sun_path) && strcmp(peer.sun_path,"/dev/socket/logdw")==0;
    char line[160];
    snprintf(line,sizeof(line)," fd=%d/domain=%d/logdw=%d",fd,domain,local_log);
    strncat(summary,line,sizeof(summary)-strlen(summary)-1);
    if(protected_n>=MAX_FDS){closedir(directory);return (*e)->NewStringUTF(e,"ERROR inherited_socket_limit");}
    protected[protected_n++]=fd; // Do not allow descriptor closure/reassignment after inventory.
    if(!local_log)blocked[blocked_n++]=fd;
  }
  closedir(directory);
  instruction(BPF_LD|BPF_W|BPF_ABS,0,0,offsetof(struct seccomp_data,arch));
  instruction(BPF_JMP|BPF_JEQ|BPF_K,1,0,AUDIT_ARCH_X86_64);deny_action();
  load_nr();instruction(BPF_JMP|BPF_JGE|BPF_K,0,1,0x40000000U);deny_action(); // Reject x32 ABI.
  deny(__NR_socket);
  const int forbidden[]={__NR_socketpair,__NR_connect,__NR_accept,__NR_accept4,
    __NR_sendto,__NR_sendmsg,__NR_sendmmsg,__NR_recvmsg,__NR_recvmmsg,
    __NR_io_uring_setup,__NR_io_uring_enter,__NR_io_uring_register,__NR_pidfd_getfd,
    __NR_execve,__NR_execveat,__NR_close_range};
  for(unsigned i=0;i<sizeof(forbidden)/sizeof(forbidden[0]);i++)deny(forbidden[i]);
  const int fd0[]={__NR_read,__NR_write,__NR_readv,__NR_writev,__NR_pread64,__NR_pwrite64,
    __NR_sendfile,__NR_vmsplice,__NR_dup,__NR_preadv,__NR_pwritev,__NR_preadv2,__NR_pwritev2,
    __NR_recvfrom,__NR_setsockopt,__NR_shutdown};
  for(unsigned i=0;i<sizeof(fd0)/sizeof(fd0[0]);i++)deny_fds(fd0[i],0,blocked,blocked_n);
  deny_fds(__NR_copy_file_range,2,blocked,blocked_n);
  deny_fds(__NR_splice,0,blocked,blocked_n);deny_fds(__NR_splice,2,blocked,blocked_n);
  deny_fds(__NR_tee,0,blocked,blocked_n);deny_fds(__NR_tee,1,blocked,blocked_n);
  deny_fds(__NR_dup2,0,blocked,blocked_n);deny_fds(__NR_dup3,0,blocked,blocked_n);
  deny_fds(__NR_dup2,1,protected,protected_n);deny_fds(__NR_dup3,1,protected,protected_n);
  deny_fds(__NR_close,0,protected,protected_n);
  // No dup via fcntl on inherited non-log sockets; ordinary F_GETFD/F_SETFD remain available.
  load_nr();instruction(BPF_JMP|BPF_JEQ|BPF_K,0,5+2*blocked_n,__NR_fcntl);
  instruction(BPF_LD|BPF_W|BPF_ABS,0,0,offsetof(struct seccomp_data,args)+8);
  instruction(BPF_JMP|BPF_JEQ|BPF_K,1,0,F_DUPFD);
  instruction(BPF_JMP|BPF_JEQ|BPF_K,0,1+2*blocked_n+1,F_DUPFD_CLOEXEC);
  instruction(BPF_LD|BPF_W|BPF_ABS,0,0,offsetof(struct seccomp_data,args));
  for(int i=0;i<blocked_n;i++){instruction(BPF_JMP|BPF_JEQ|BPF_K,0,1,blocked[i]);deny_action();}
  instruction(BPF_RET|BPF_K,0,0,SECCOMP_RET_ALLOW);
  instruction(BPF_RET|BPF_K,0,0,SECCOMP_RET_ALLOW);
  struct sock_fprog program={(unsigned short)count,filter};
  if(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)){return (*e)->NewStringUTF(e,"ERROR no_new_privs");}
  errno=0;
  int result=syscall(__NR_seccomp,SECCOMP_SET_MODE_FILTER,SECCOMP_FILTER_FLAG_TSYNC,&program);
  char tail[96];snprintf(tail,sizeof(tail)," tsync=%d errno=%d rules=%u blocked=%d protected=%d",result,errno,count,blocked_n,protected_n);
  strncat(summary,tail,sizeof(summary)-strlen(summary)-1);
  return (*e)->NewStringUTF(e,summary);
}
JNIEXPORT void JNICALL Java_com_thoughts_app_offline_NativeNetworkGuard_attempt(JNIEnv* e,jobject self,jint mode) {
  (void)e;(void)self;
  struct sockaddr_in address={.sin_family=AF_INET,.sin_port=htons(9)};
  inet_pton(AF_INET,"192.0.2.1",&address.sin_addr);
  switch(mode) {
    case 1: socket(AF_INET,SOCK_STREAM,0);break;
    case 2: socket(AF_INET6,SOCK_STREAM,0);break;
    case 3: {struct addrinfo* found=NULL;getaddrinfo("guard-probe.invalid",NULL,NULL,&found);if(found)freeaddrinfo(found);break;}
    case 4: write(inherited_fd,"x",1);break;
    case 5: sendto(inherited_fd,"x",1,0,(struct sockaddr*)&address,sizeof(address));break;
    case 6: connect(inherited_fd,(struct sockaddr*)&address,sizeof(address));break;
    case 7: pthread_mutex_lock(&worker_lock);worker_mode=1;pthread_cond_signal(&worker_signal);pthread_mutex_unlock(&worker_lock);pthread_join(worker,NULL);break;
    default: pthread_mutex_lock(&worker_lock);worker_mode=2;pthread_cond_signal(&worker_signal);pthread_mutex_unlock(&worker_lock);pthread_join(worker,NULL);break;
  }
}
