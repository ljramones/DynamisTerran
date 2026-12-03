package org.dynamisengine.terrain.vulkan;

import java.io.IOException;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import org.dynamisengine.gpu.api.compute.GpuInterop;
import org.dynamisengine.terrain.api.gpu.TerrainGpuResources;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.vulkan.VK10.*;

/** A one-pixel external renderer. The fragment shader discards when the bound ground height differs. */
final class TerrainHeightDraw implements AutoCloseable {
    private final MemoryStack stack;
    private final VkDevice device;
    private final VkQueue queue;
    private final LongBuffer out;
    private final ArrayDeque<Runnable> destroy = new ArrayDeque<>();

    private TerrainHeightDraw(GpuInterop.NativeDevice host, MemoryStack stack) {
        this.stack = stack;
        // Borrow dispatch handles from the renderer. This test uses only core Vulkan 1.0 entry points.
        var instance = new VkInstance(host.instance(), VkInstanceCreateInfo.calloc(stack).sType$Default());
        var physical = new VkPhysicalDevice(host.physicalDevice(), instance);
        device = new VkDevice(host.device(), physical, VkDeviceCreateInfo.calloc(stack).sType$Default());
        queue = new VkQueue(host.queue(), device);
        out = stack.mallocLong(1);
    }
    static void verify(GpuInterop.NativeDevice host, TerrainGpuResources tile, float expected, Runnable unload) {
        try (var stack = MemoryStack.stackPush(); var draw = new TerrainHeightDraw(host, stack)) {
            draw.draw(host.queueFamily(), tile, expected, unload);
        }
    }
    private long shader(String resource) {
        try (var input = TerrainHeightDraw.class.getResourceAsStream("/terrain-draw/" + resource + ".spv")) {
            assertNotNull(input);
            byte[] bytes = input.readAllBytes();
            var code = stack.malloc(bytes.length).put(bytes).flip();
            var info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code);
            assertEquals(VK_SUCCESS, vkCreateShaderModule(device, info, null, out));
            long shader = out.get(0);
            destroy.push(() -> vkDestroyShaderModule(device, shader, null));
            return shader;
        } catch (IOException ex) { throw new AssertionError(ex); }
    }
    private void draw(int family, TerrainGpuResources tile, float expected, Runnable unload) {
        var binding = VkDescriptorSetLayoutBinding.calloc(1, stack);
        binding.get(0).binding(0).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
        var setInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(binding);
        assertEquals(VK_SUCCESS, vkCreateDescriptorSetLayout(device, setInfo, null, out));
        long setLayout = out.get(0);
        destroy.push(() -> vkDestroyDescriptorSetLayout(device, setLayout, null));
        var sizes = VkDescriptorPoolSize.calloc(1, stack);
        sizes.get(0).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1);
        var poolInfo = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(1).pPoolSizes(sizes);
        assertEquals(VK_SUCCESS, vkCreateDescriptorPool(device, poolInfo, null, out));
        long pool = out.get(0);
        destroy.push(() -> vkDestroyDescriptorPool(device, pool, null));
        var alloc = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(setLayout));
        assertEquals(VK_SUCCESS, vkAllocateDescriptorSets(device, alloc, out));
        long set = out.get(0);
        var image = VkDescriptorImageInfo.calloc(1, stack);
        image.get(0).imageView(tile.heightmapImage()).sampler(tile.samplerRef().handle()).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
        var writes = VkWriteDescriptorSet.calloc(1, stack);
        writes.get(0).sType$Default().dstSet(set).dstBinding(0).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                .descriptorCount(1).pImageInfo(image);
        vkUpdateDescriptorSets(device, writes, null);
        var pushes = VkPushConstantRange.calloc(1, stack);
        pushes.get(0).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT).size(4);
        var layoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout)).pPushConstantRanges(pushes);
        assertEquals(VK_SUCCESS, vkCreatePipelineLayout(device, layoutInfo, null, out));
        long layout = out.get(0);
        destroy.push(() -> vkDestroyPipelineLayout(device, layout, null));
        var subpass = VkSubpassDescription.calloc(1, stack);
        subpass.get(0).pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS);
        assertEquals(VK_SUCCESS, vkCreateRenderPass(device, VkRenderPassCreateInfo.calloc(stack).sType$Default().pSubpasses(subpass), null, out));
        long pass = out.get(0);
        destroy.push(() -> vkDestroyRenderPass(device, pass, null));
        var fbInfo = VkFramebufferCreateInfo.calloc(stack).sType$Default().renderPass(pass).width(1).height(1).layers(1);
        assertEquals(VK_SUCCESS, vkCreateFramebuffer(device, fbInfo, null, out));
        long framebuffer = out.get(0);
        destroy.push(() -> vkDestroyFramebuffer(device, framebuffer, null));
        long pipeline = pipeline(layout, pass);

        var queryInfo = VkQueryPoolCreateInfo.calloc(stack).sType$Default().queryType(VK_QUERY_TYPE_OCCLUSION).queryCount(2);
        assertEquals(VK_SUCCESS, vkCreateQueryPool(device, queryInfo, null, out));
        long queries = out.get(0);
        destroy.push(() -> vkDestroyQueryPool(device, queries, null));
        var commands = VkCommandPoolCreateInfo.calloc(stack).sType$Default().queueFamilyIndex(family);
        assertEquals(VK_SUCCESS, vkCreateCommandPool(device, commands, null, out));
        long commandPool = out.get(0);
        destroy.push(() -> vkDestroyCommandPool(device, commandPool, null));
        var commandInfo = VkCommandBufferAllocateInfo.calloc(stack).sType$Default().commandPool(commandPool)
                .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1);
        var pointer = stack.mallocPointer(1);
        assertEquals(VK_SUCCESS, vkAllocateCommandBuffers(device, commandInfo, pointer));
        var cmd = new VkCommandBuffer(pointer.get(0), device);
        assertEquals(VK_SUCCESS, vkBeginCommandBuffer(cmd, VkCommandBufferBeginInfo.calloc(stack).sType$Default()));
        vkCmdResetQueryPool(cmd, queries, 0, 2);
        var begin = VkRenderPassBeginInfo.calloc(stack).sType$Default().renderPass(pass).framebuffer(framebuffer);
        begin.renderArea().extent().set(1, 1);
        vkCmdBeginRenderPass(cmd, begin, VK_SUBPASS_CONTENTS_INLINE);
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, stack.longs(set), null);
        for (int i = 0; i < 2; i++) {
            vkCmdPushConstants(cmd, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, stack.floats(i == 0 ? expected : expected + 1));
            vkCmdBeginQuery(cmd, queries, i, 0);
            vkCmdDraw(cmd, 3, 1, 0, 0);
            vkCmdEndQuery(cmd, queries, i);
        }
        vkCmdEndRenderPass(cmd);
        assertEquals(VK_SUCCESS, vkEndCommandBuffer(cmd));
        assertEquals(VK_SUCCESS, vkCreateFence(device, VkFenceCreateInfo.calloc(stack).sType$Default(), null, out));
        long fence = out.get(0);
        destroy.push(() -> vkDestroyFence(device, fence, null));

        // The only references to the tile resources during this native submission are in the external draw lease.
        unload.run();
        var submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(stack.pointers(cmd));
        assertEquals(VK_SUCCESS, vkQueueSubmit(queue, submit, fence));
        assertEquals(VK_SUCCESS, vkWaitForFences(device, fence, true, 20_000_000_000L));
        var pixels = stack.ints(0, 0);
        assertEquals(VK_SUCCESS, vkGetQueryPoolResults(device, queries, 0, 2, pixels, 4, VK_QUERY_RESULT_WAIT_BIT));
        assertTrue(pixels.get(0) > 0, "The uploaded height must produce a visible fragment");
        assertEquals(0, pixels.get(1), "The different expected height must discard the fragment");
    }
    private long pipeline(long layout, long pass) {
        var stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
        stages.get(0).sType$Default().stage(VK_SHADER_STAGE_VERTEX_BIT).module(shader("fullscreen.vert")).pName(stack.UTF8("main"));
        stages.get(1).sType$Default().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(shader("height.frag")).pName(stack.UTF8("main"));
        var viewport = VkViewport.calloc(1, stack);
        viewport.get(0).width(1).height(1).maxDepth(1);
        var scissor = VkRect2D.calloc(1, stack);
        scissor.get(0).extent().set(1, 1);
        var info = VkGraphicsPipelineCreateInfo.calloc(1, stack);
        info.get(0).sType$Default().layout(layout).renderPass(pass).pStages(stages)
                .pVertexInputState(VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default())
                .pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST))
                .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().pViewports(viewport).pScissors(scissor))
                .pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default().polygonMode(VK_POLYGON_MODE_FILL).lineWidth(1))
                .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(VK_SAMPLE_COUNT_1_BIT))
                .pColorBlendState(VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default());
        assertEquals(VK_SUCCESS, vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, info, null, out));
        long pipeline = out.get(0);
        destroy.push(() -> vkDestroyPipeline(device, pipeline, null));
        return pipeline;
    }
    @Override public void close() {
        vkQueueWaitIdle(queue);
        while (!destroy.isEmpty()) destroy.pop().run();
    }
}
