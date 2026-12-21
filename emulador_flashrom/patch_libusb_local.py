import os

def run_patch():
    # ----------------------------------------
    # A) PARCHE PARA CORE.C (Gestión de la conexión)
    # ----------------------------------------
    core_path = 'core.c'
    if os.path.exists(core_path):
        print("Parcheando core.c...")
        with open(core_path, 'r') as f:
            lines = f.readlines()

        for i, line in enumerate(lines):
            if '#include <stdio.h>' in line:
                lines.insert(i + 1, '#include <stdlib.h>\n#include <stdint.h>\n')
                break

        for i, line in enumerate(lines):
            if 'r = usbi_backend.init(_ctx);' in line:
                for j in range(i, i + 10):
                    if 'if (r) {' in lines[j] or 'if (r)' in lines[j]:
                        lines[j] = '\t\t\tif (r) { r = 0; /* HACK local: Ignorar fallo netlink/udev */ }\n\t\t\tif (0)\n'
                        break
                break

        for i, line in enumerate(lines):
            if 'ssize_t API_EXPORTED libusb_get_device_list' in line:
                for j in range(i, i + 20):
                    if 'ssize_t i, len' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f1 = getenv("ANDROID_USB_FD");\n',
                            '\tif (!f1) {\n',
                            '\t\t*list = calloc(1, sizeof(void*));\n',
                            '\t\treturn 0;\n',
                            '\t}\n',
                            '\tfprintf(stderr, "[LIBUSB-HACK] Creando dispositivo emulado en la lista\\n");\n',
                            '\tret = calloc(2, sizeof(void*));\n',
                            '\tstruct libusb_device *d = usbi_alloc_device(usbi_get_context(ctx), 0);\n',
                            '\tret[0] = d; ret[1] = NULL; *list = ret;\n',
                            '\tif (discdevs) discovered_devs_free(discdevs);\n',
                            '\treturn 1;\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_open(' in line:
                for j in range(i, i + 20):
                    if 'int r;' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f2 = getenv("ANDROID_USB_FD");\n',
                            '\tif (f2) {\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] libusb_open llamado! Envolviendo FD %s\\n", f2);\n',
                            '\t\tint fd = atoi(f2);\n',
                            '\t\treturn libusb_wrap_sys_device(ctx, (intptr_t)fd, dev_handle);\n',
                            '\t}\n'
                        ]
                        break
                break

        # ftdi_usb_open_dev (libftdi) llama a libusb_get_configuration(); sin este
        # bypass haria un control IN por el socket y el emulador nunca responderia.
        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_configuration(' in line:
                for j in range(i, i + 5):
                    if lines[j].strip() == '{':
                        lines.insert(j + 1, '\tif (getenv("ANDROID_USB_FD")) {\n\t\tif (config) *config = 1;\n\t\treturn 0;\n\t}\n')
                        break
                break

        with open(core_path, 'w') as f:
            f.writelines(lines)

    # ----------------------------------------
    # B) PARCHE PARA DESCRIPTOR.C (Lector de Descriptor con read() local)
    # ----------------------------------------
    desc_path = 'descriptor.c'
    if os.path.exists(desc_path):
        print("Parcheando descriptor.c...")
        with open(desc_path, 'r') as f:
            lines = f.readlines()

        for i, line in enumerate(lines):
            if '#include <stdio.h>' in line or '#include <string.h>' in line:
                lines.insert(i + 1, '#include <stdio.h>\n#include <stdlib.h>\n#include <unistd.h>\n#include <errno.h>\n#include <string.h>\nunsigned char g_android_usb_fd_desc[18];\nint g_android_usb_fd_desc_valid = 0;\n')
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_device_descriptor(' in line:
                for j in range(i, i + 15):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f_fd = getenv("ANDROID_USB_FD");\n',
                            '\tif (f_fd) {\n',
                            '\t\tstatic unsigned char cached_desc[18];\n',
                            '\t\tstatic int has_cached_desc = 0;\n',
                            '\t\tint fd = atoi(f_fd);\n',
                            '\t\tunsigned char buf[18];\n',
                            '\t\tif (!has_cached_desc) {\n',
                            '\t\t\tfprintf(stderr, "[LIBUSB-HACK] Leyendo Descriptor del FD %d... ", fd);\n',
                            '\t\t\tssize_t res = read(fd, buf, 18);\n',
                            '\t\t\tif (res == 18) {\n',
                            '\t\t\t\tmemcpy(cached_desc, buf, 18);\n',
                            '\t\t\t\tmemcpy(g_android_usb_fd_desc, buf, 18);\n',
                            '\t\t\t\tg_android_usb_fd_desc_valid = 1;\n',
                            '\t\t\t\thas_cached_desc = 1;\n',
                            '\t\t\t} else {\n',
                            '\t\t\t\tfprintf(stderr, "FALLO! (res=%ld, errno=%d: %s)\\n", (long)res, errno, strerror(errno));\n',
                            '\t\t\t\treturn -1;\n',
                            '\t\t\t}\n',
                            '\t\t}\n',
                            '\t\tmemcpy(buf, cached_desc, 18);\n',
                            '\t\tdesc->bLength = buf[0];\n',
                            '\t\tdesc->bDescriptorType = buf[1];\n',
                            '\t\tdesc->bcdUSB = (buf[3] << 8) | buf[2];\n',
                            '\t\tdesc->bDeviceClass = buf[4];\n',
                            '\t\tdesc->bDeviceSubClass = buf[5];\n',
                            '\t\tdesc->bDeviceProtocol = buf[6];\n',
                            '\t\tdesc->bMaxPacketSize0 = buf[7];\n',
                            '\t\tdesc->idVendor = (buf[9] << 8) | buf[8];\n',
                            '\t\tdesc->idProduct = (buf[11] << 8) | buf[10];\n',
                            '\t\tdesc->bcdDevice = (buf[13] << 8) | buf[12];\n',
                            '\t\tdesc->iManufacturer = buf[14];\n',
                            '\t\tdesc->iProduct = buf[15];\n',
                            '\t\tdesc->iSerialNumber = buf[16];\n',
                            '\t\tdesc->bNumConfigurations = buf[17];\n',
                            '\t\tif (dev) memcpy(&dev->device_descriptor, desc, sizeof(struct libusb_device_descriptor));\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] EXITO! VID=%04x PID=%04x\\n", desc->idVendor, desc->idProduct);\n',
                            '\t\treturn 0;\n',
                            '\t}\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_config_descriptor(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f_fd = getenv("ANDROID_USB_FD");\n',
                            '\tif (f_fd) {\n',
                            '\t\tstatic const unsigned char ftdi_raw_config[32] = {\n',
                            '\t\t\t0x09, 0x02, 0x20, 0x00, 0x01, 0x01, 0x00, 0x80, 0xfa,\n',
                            '\t\t\t0x09, 0x04, 0x00, 0x00, 0x02, 0xff, 0xff, 0xff, 0x00,\n',
                            '\t\t\t0x07, 0x05, 0x81, 0x02, 0x00, 0x02, 0x00,\n',
                            '\t\t\t0x07, 0x05, 0x02, 0x02, 0x00, 0x02, 0x00\n',
                            '\t\t};\n',
                            '\t\tstatic const unsigned char ch341a_raw_config[32] = {\n',
                            '\t\t\t0x09, 0x02, 0x20, 0x00, 0x01, 0x01, 0x00, 0x80, 0x32,\n',
                            '\t\t\t0x09, 0x04, 0x00, 0x00, 0x02, 0xff, 0x00, 0x00, 0x00,\n',
                            '\t\t\t0x07, 0x05, 0x02, 0x02, 0x20, 0x00, 0x00,\n',
                            '\t\t\t0x07, 0x05, 0x82, 0x02, 0x20, 0x00, 0x00\n',
                            '\t\t};\n',
                            '\t\tconst unsigned char *cfg_buf = (dev && dev->device_descriptor.idVendor == 0x0403) ? ftdi_raw_config : ch341a_raw_config;\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] libusb_get_config_descriptor interceptado para VID=%04x\\n", dev ? dev->device_descriptor.idVendor : 0);\n',
                            '\t\treturn raw_desc_to_config(DEVICE_CTX(dev), cfg_buf, 32, config);\n',
                            '\t}\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_active_config_descriptor(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tif (getenv("ANDROID_USB_FD")) return libusb_get_config_descriptor(dev, 0, config);\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_config_descriptor_by_value(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tif (getenv("ANDROID_USB_FD")) return libusb_get_config_descriptor(dev, 0, config);\n'
                        ]
                        break
                break

        with open(desc_path, 'w') as f:
            f.writelines(lines)

    # ----------------------------------------
    # B2) PARCHE PARA SYNC.C (Control transfers emulados sin tocar el socket)
    # ----------------------------------------
    sync_path = 'sync.c'
    if os.path.exists(sync_path):
        print("Parcheando sync.c...")
        with open(sync_path, 'r') as f:
            content = f.read()
        if 'g_android_usb_fd_desc' not in content:
            anchor = '#include <string.h>'
            insert = (
                '\n#include <stdlib.h>\n#include <string.h>\n'
                'extern unsigned char g_android_usb_fd_desc[18];\n'
                'extern int g_android_usb_fd_desc_valid;\n'
            )
            if anchor in content:
                content = content.replace(anchor, anchor + insert, 1)
        if 'getenv("ANDROID_USB_FD")' not in content:
            control_early = (
                '\tif (getenv("ANDROID_USB_FD")) {\n'
                '\t\tif (bmRequestType == 0x80 && bRequest == LIBUSB_REQUEST_GET_DESCRIPTOR &&\n'
                '\t\t    ((wValue >> 8) == LIBUSB_DT_DEVICE) && data) {\n'
                '\t\t\tuint16_t n = wLength < 18 ? wLength : 18;\n'
                '\t\t\tif (g_android_usb_fd_desc_valid)\n'
                '\t\t\t\tmemcpy(data, g_android_usb_fd_desc, n);\n'
                '\t\t\telse\n'
                '\t\t\t\tmemset(data, 0, n);\n'
                '\t\t\treturn (int)n;\n'
                '\t\t}\n'
                '\t\tif ((bmRequestType & LIBUSB_ENDPOINT_IN) && data && wLength)\n'
                '\t\t\tmemset(data, 0, wLength);\n'
                '\t\treturn (int)wLength;\n'
                '\t}\n'
            )
            lines = content.splitlines(True)
            for i, line in enumerate(lines):
                if 'int API_EXPORTED libusb_control_transfer(' in line:
                    for j in range(i, i + 25):
                        if 'assert(dev_handle);' in lines[j]:
                            lines.insert(j + 1, control_early)
                            break
                    break
            content = ''.join(lines)
        with open(sync_path, 'w') as f:
            f.write(content)

    # ----------------------------------------
    # C) PARCHE PARA LINUX_USBFS.C (Bypass ioctls y descriptor caching en emulación)
    # ----------------------------------------
    linux_usbfs_path = 'os/linux_usbfs.c'
    if os.path.exists(linux_usbfs_path):
        print("Parcheando os/linux_usbfs.c...")
        with open(linux_usbfs_path, 'r') as f:
            lines = f.readlines()

        for i, line in enumerate(lines):
            if 'assert(init_count != 0);' in line:
                lines[i] = '\tif (init_count == 0) return;\n'

        for i, line in enumerate(lines):
            if '/* cache descriptors in memory */' in line:
                lines.insert(i, '\tif (getenv("ANDROID_USB_FD")) {\n\t\tunsigned char mock_desc_ftdi[50] = {\n\t\t\t18, 1, 0x00, 0x02, 0, 0, 0, 64, 0x03, 0x04, 0x14, 0x60, 0, 9, 0, 0, 0, 1,\n\t\t\t9, 2, 32, 0, 1, 1, 0, 0x80, 50,\n\t\t\t9, 4, 0, 0, 2, 0xff, 0xff, 0xff, 0,\n\t\t\t7, 5, 0x81, 2, 0, 2, 0,\n\t\t\t7, 5, 0x02, 2, 0, 2, 0\n\t\t};\n\t\tunsigned char mock_desc_ch341a[50] = {\n\t\t\t18, 1, 0x00, 0x02, 0xff, 0, 0, 64, 0x86, 0x1a, 0x12, 0x55, 0, 1, 0, 0, 0, 1,\n\t\t\t9, 2, 32, 0, 1, 1, 0, 0x80, 50,\n\t\t\t9, 4, 0, 0, 2, 0xff, 0, 0, 0,\n\t\t\t7, 5, 0x02, 2, 64, 0, 0,\n\t\t\t7, 5, 0x82, 2, 64, 0, 0\n\t\t};\n\t\tunsigned char *sel = (dev->device_descriptor.idVendor == 0x0403) ? mock_desc_ftdi : mock_desc_ch341a;\n\t\tdev->speed = (dev->device_descriptor.idVendor == 0x0403) ? LIBUSB_SPEED_HIGH : LIBUSB_SPEED_FULL;\n\t\tpriv->descriptors = malloc(50);\n\t\tmemcpy(priv->descriptors, sel, 50);\n\t\tpriv->descriptors_len = 50;\n\t\tr = parse_config_descriptors(dev);\n\t\tif (r >= 0) {\n\t\t\tmemcpy(&dev->device_descriptor, priv->descriptors, LIBUSB_DT_DEVICE_SIZE);\n\t\t}\n\t\treturn r;\n\t}\n\n')
                break

        for i, line in enumerate(lines):
            if 'static int op_detach_kernel_driver(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines.insert(j + 1, '\tif (getenv("ANDROID_USB_FD")) {\n\t\treturn 0;\n\t}\n')
                        break
                break

        for i, line in enumerate(lines):
            if 'static int op_handle_events(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines.insert(j + 1, '\tif (getenv("ANDROID_USB_FD")) {\n\t\treturn 0;\n\t}\n')
                        break
                break

        for i, line in enumerate(lines):
            if 'r = ioctl(fd, IOCTL_USBFS_CONNECTINFO, &ci);' in line:
                lines[i+1:i+9] = [
                    '\t\tif (r < 0) {\n',
                    '\t\t\tif (getenv("ANDROID_USB_FD")) {\n',
                    '\t\t\t\tbusnum = 1;\n',
                    '\t\t\t\tdevaddr = 1;\n',
                    '\t\t\t} else {\n',
                    '\t\t\t\tusbi_err(ctx, "connectinfo failed, errno=%d", errno);\n',
                    '\t\t\t\treturn LIBUSB_ERROR_IO;\n',
                    '\t\t\t}\n',
                    '\t\t} else {\n',
                    '\t\t\tbusnum = 0;\n',
                    '\t\t\tdevaddr = ci.devnum;\n',
                    '\t\t}\n'
                ]
                break

        for i, line in enumerate(lines):
            if 'static int claim_interface(' in line:
                for j in range(i, i + 10):
                    if 'int r = ioctl(fd, IOCTL_USBFS_CLAIMINTERFACE, &iface);' in lines[j]:
                        lines[j] = '\tint r = getenv("ANDROID_USB_FD") ? 0 : ioctl(fd, IOCTL_USBFS_CLAIMINTERFACE, &iface);\n'
                        break
                break

        for i, line in enumerate(lines):
            if 'static int release_interface(' in line:
                for j in range(i, i + 10):
                    if 'int r = ioctl(fd, IOCTL_USBFS_RELEASEINTERFACE, &iface);' in lines[j]:
                        lines[j] = '\tint r = getenv("ANDROID_USB_FD") ? 0 : ioctl(fd, IOCTL_USBFS_RELEASEINTERFACE, &iface);\n'
                        break
                break

        with open(linux_usbfs_path, 'w') as f:
            f.writelines(lines)

    # ----------------------------------------
    # D) PARCHE PARA IO.C (I/O emulada: IN diferidas y OUT directas)
    # ----------------------------------------
    io_path = 'io.c'
    if os.path.exists(io_path):
        print("Parcheando io.c...")
        with open(io_path, 'r') as f:
            content = f.read()

        helpers = r'''
/* MOCK_ANDROID_USB_HELPERS */
#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>
#include <errno.h>
#include <string.h>
#include <stdint.h>
#include <poll.h>
#include <sys/time.h>

extern unsigned char g_android_usb_fd_desc[18];
extern int g_android_usb_fd_desc_valid;

#define MOCK_USB_QUEUE_MAX 256
static struct libusb_transfer *mock_done_queue[MOCK_USB_QUEUE_MAX];
static int mock_done_count = 0;
static struct libusb_transfer *mock_in_queue[MOCK_USB_QUEUE_MAX];
static long long mock_in_deadline[MOCK_USB_QUEUE_MAX];
static int mock_in_count = 0;

static long long mock_now_ms(void)
{
	struct timeval tv;
	if (gettimeofday(&tv, NULL) != 0)
		return 0;
	return (long long)tv.tv_sec * 1000LL + (long long)(tv.tv_usec / 1000L);
}

static int mock_write_all(int fd, const void *buf, size_t len)
{
	const unsigned char *p = (const unsigned char *)buf;
	size_t total = 0;
	while (total < len) {
		ssize_t w = write(fd, p + total, len - total);
		if (w < 0 && errno == EINTR)
			continue;
		if (w <= 0)
			return 0;
		total += (size_t)w;
	}
	return 1;
}

static int mock_read_exact_poll(int fd, void *buf, size_t len, int timeout_ms)
{
	unsigned char *p = (unsigned char *)buf;
	size_t total = 0;
	long long start = mock_now_ms();
	long long limit = timeout_ms > 0 ? timeout_ms : 1;

	while (total < len) {
		long long remain = limit - (mock_now_ms() - start);
		struct pollfd pfd;
		int pr;
		ssize_t r;
		if (remain < 0)
			remain = 0;
		pfd.fd = fd;
		pfd.events = POLLIN;
		pfd.revents = 0;
		pr = poll(&pfd, 1, (int)remain);
		if (pr < 0 && errno == EINTR)
			continue;
		if (pr <= 0)
			return 0;
		if (!(pfd.revents & (POLLIN | POLLHUP | POLLERR)))
			return 0;
		r = read(fd, p + total, len - total);
		if (r < 0 && errno == EINTR)
			continue;
		if (r <= 0)
			return 0;
		total += (size_t)r;
	}
	return 1;
}

static void mock_queue_done(struct libusb_transfer *transfer)
{
	if (mock_done_count < MOCK_USB_QUEUE_MAX)
		mock_done_queue[mock_done_count++] = transfer;
}

static void mock_flush_done(void)
{
	struct libusb_transfer *local[MOCK_USB_QUEUE_MAX];
	int count = mock_done_count;
	int k;
	if (count > MOCK_USB_QUEUE_MAX)
		count = MOCK_USB_QUEUE_MAX;
	for (k = 0; k < count; k++)
		local[k] = mock_done_queue[k];
	mock_done_count = 0;
	for (k = 0; k < count; k++) {
		if (local[k] && local[k]->callback)
			local[k]->callback(local[k]);
	}
}

static void mock_drop_in_head(void)
{
	int k;
	if (mock_in_count <= 0)
		return;
	for (k = 1; k < mock_in_count; k++) {
		mock_in_queue[k - 1] = mock_in_queue[k];
		mock_in_deadline[k - 1] = mock_in_deadline[k];
	}
	mock_in_count--;
}

static void mock_process_in(int fd, int wait_ms)
{
	while (mock_in_count > 0) {
		struct libusb_transfer *t = mock_in_queue[0];
		long long now = mock_now_ms();
		struct pollfd pfd;
		int pr;
		unsigned char lenbuf[4];
		uint32_t resp_len;
		uint32_t capacity;
		uint32_t take;
		uint32_t got = 0;
		uint32_t rest;
		int ok = 1;

		if (mock_in_deadline[0] > 0 && now >= mock_in_deadline[0]) {
			t->status = LIBUSB_TRANSFER_TIMED_OUT;
			t->actual_length = 0;
			mock_drop_in_head();
			mock_queue_done(t);
			wait_ms = 0;
			continue;
		}
		pfd.fd = fd;
		pfd.events = POLLIN;
		pfd.revents = 0;
		pr = poll(&pfd, 1, wait_ms);
		if (pr < 0 && errno == EINTR)
			continue;
		if (pr <= 0)
			break;
		if (!(pfd.revents & (POLLIN | POLLHUP | POLLERR)))
			break;
		if (!mock_read_exact_poll(fd, lenbuf, 4, 1000)) {
			t->status = LIBUSB_TRANSFER_ERROR;
			t->actual_length = 0;
			mock_drop_in_head();
			mock_queue_done(t);
			break;
		}
		resp_len = (uint32_t)lenbuf[0] | ((uint32_t)lenbuf[1] << 8) |
			   ((uint32_t)lenbuf[2] << 16) | ((uint32_t)lenbuf[3] << 24);
		capacity = t->length > 0 ? (uint32_t)t->length : 0;
		take = resp_len < capacity ? resp_len : capacity;
		if (take > 0) {
			if (mock_read_exact_poll(fd, t->buffer, take, 1000))
				got = take;
			else
				ok = 0;
		}
		rest = resp_len - take;
		while (rest > 0) {
			unsigned char discard[256];
			uint32_t chunk = rest < (uint32_t)sizeof(discard) ? rest : (uint32_t)sizeof(discard);
			if (!mock_read_exact_poll(fd, discard, chunk, 1000)) {
				ok = 0;
				break;
			}
			rest -= chunk;
		}
		t->actual_length = ok ? (int)got : 0;
		t->status = ok ? LIBUSB_TRANSFER_COMPLETED : LIBUSB_TRANSFER_ERROR;
		mock_drop_in_head();
		mock_queue_done(t);
		wait_ms = 0;
	}
}
'''
        if 'MOCK_ANDROID_USB_HELPERS' not in content:
            content = content.replace('#include "libusbi.h"\n', '#include "libusbi.h"\n' + helpers, 1)

        submit_early = r'''
	/* MOCK_ANDROID_USB_SUBMIT */
	char *env_fd = getenv("ANDROID_USB_FD");
	if (env_fd) {
		int fd = atoi(env_fd);
		if (transfer->type == LIBUSB_TRANSFER_TYPE_CONTROL) {
			if (transfer->buffer && transfer->length >= LIBUSB_CONTROL_SETUP_SIZE) {
				unsigned char bmRequestType = transfer->buffer[0];
				unsigned char bRequest = transfer->buffer[1];
				uint16_t wValue = (uint16_t)(transfer->buffer[2] | (transfer->buffer[3] << 8));
				uint16_t wLength = (uint16_t)(transfer->buffer[6] | (transfer->buffer[7] << 8));
				int data_len = wLength;
				if (transfer->length - LIBUSB_CONTROL_SETUP_SIZE < data_len)
					data_len = transfer->length - LIBUSB_CONTROL_SETUP_SIZE;
				if (data_len < 0)
					data_len = 0;
				if (bmRequestType & LIBUSB_ENDPOINT_IN) {
					unsigned char *data = transfer->buffer + LIBUSB_CONTROL_SETUP_SIZE;
					if (data_len > 0)
						memset(data, 0, (size_t)data_len);
					if (bmRequestType == 0x80 && bRequest == LIBUSB_REQUEST_GET_DESCRIPTOR &&
					    ((wValue >> 8) == LIBUSB_DT_DEVICE) && data_len > 0 &&
					    g_android_usb_fd_desc_valid) {
						int copy_len = data_len < 18 ? data_len : 18;
						memcpy(data, g_android_usb_fd_desc, (size_t)copy_len);
					}
				}
				transfer->actual_length = data_len;
				transfer->status = LIBUSB_TRANSFER_COMPLETED;
				mock_queue_done(transfer);
				return 0;
			}
		}
		if ((transfer->endpoint & 0x80) == 0x80) {
			/* Bulk/Interrupt IN: se difiere hasta que el emulador responda. */
			transfer->actual_length = 0;
			transfer->status = LIBUSB_TRANSFER_COMPLETED;
			if (mock_in_count < MOCK_USB_QUEUE_MAX) {
				mock_in_queue[mock_in_count] = transfer;
				mock_in_deadline[mock_in_count] = transfer->timeout > 0 ?
					mock_now_ms() + (long long)transfer->timeout : 0;
				mock_in_count++;
			} else {
				transfer->status = LIBUSB_TRANSFER_ERROR;
				mock_queue_done(transfer);
			}
			return 0;
		} else {
			/* Bulk/Interrupt OUT: se escribe de inmediato al emulador. */
			int ok = 1;
			uint32_t len = (uint32_t)transfer->length;
			if (!mock_write_all(fd, &len, 4))
				ok = 0;
			if (ok && transfer->length > 0 &&
			    !mock_write_all(fd, transfer->buffer, (size_t)transfer->length))
				ok = 0;
			transfer->actual_length = ok ? transfer->length : 0;
			transfer->status = ok ? LIBUSB_TRANSFER_COMPLETED : LIBUSB_TRANSFER_ERROR;
			mock_queue_done(transfer);
			return 0;
		}
	}
'''
        if 'MOCK_ANDROID_USB_SUBMIT' not in content:
            lines = content.splitlines(True)
            for i, line in enumerate(lines):
                if 'int API_EXPORTED libusb_submit_transfer' in line:
                    for j in range(i, i + 10):
                        if lines[j].strip() == '{':
                            lines.insert(j + 1, submit_early)
                            break
                    break
            content = ''.join(lines)

        events_early = r'''
	/* MOCK_ANDROID_USB_EVENTS */
	char *env_fd = getenv("ANDROID_USB_FD");
	if (env_fd) {
		int fd = atoi(env_fd);
		int wait_ms = 50;
		if (tv) {
			long long ms = (long long)tv->tv_sec * 1000LL + (long long)tv->tv_usec / 1000LL;
			if (ms == 0 && (tv->tv_sec > 0 || tv->tv_usec > 0))
				ms = 1;
			if (ms < 0)
				ms = 0;
			if (ms < wait_ms)
				wait_ms = (int)ms;
		}
		mock_flush_done();
		mock_process_in(fd, wait_ms);
		mock_flush_done();
		return 0;
	}
'''
        if 'MOCK_ANDROID_USB_EVENTS' not in content:
            lines = content.splitlines(True)
            for i, line in enumerate(lines):
                if 'int API_EXPORTED libusb_handle_events_timeout_completed' in line:
                    for j in range(i, i + 10):
                        if lines[j].strip() == '{':
                            lines.insert(j + 1, events_early)
                            break
                    break
            content = ''.join(lines)

        with open(io_path, 'w') as f:
            f.write(content)

if __name__ == "__main__":
    run_patch()
