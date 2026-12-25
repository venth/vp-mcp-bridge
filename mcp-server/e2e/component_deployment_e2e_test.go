//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestComponentAndDeploymentE2E(t *testing.T) {
	requireBridgeOnline(t)
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	var createdCompDiagID string
	var createdOuterCompID string
	var createdPort1ID string
	var createdDepDiagID string
	var createdDeviceNodeID string
	var createdDepSpecID string
	var createdManifestID string

	// 1. Component Diagram full round-trip.
	t.Run("component_diagram_round_trip", func(t *testing.T) {
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})

		diag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type":  "ComponentDiagram",
			"name":          "E2E Checkout Architecture",
			"documentation": "Headless E2E Component Diagram",
		})
		if diag.Type != "ComponentDiagram" {
			t.Fatalf("expected ComponentDiagram type, got %q", diag.Type)
		}
		createdCompDiagID = diag.ID

		// Outer Component (indirectly_instantiated: true) + nested Component + Interface + second Component.
		outerComp := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Component",
			"name":       "CheckoutPlatform",
			"component": map[string]any{
				"indirectly_instantiated": true,
			},
		})
		if outerComp.Component == nil || outerComp.Component.IndirectlyInstantiated == nil || !*outerComp.Component.IndirectlyInstantiated {
			t.Fatalf("expected outer Component indirectlyInstantiated=true, got %+v", outerComp.Component)
		}
		createdOuterCompID = outerComp.ID

		nestedComp := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Component",
			"name":       "PricingEngine",
			"parent_id":  outerComp.ID,
		})
		if nestedComp.ParentID != outerComp.ID {
			t.Errorf("expected nested Component parentId=%q, got %q", outerComp.ID, nestedComp.ParentID)
		}

		paymentIface := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Interface",
			"name":       "PaymentGatewayAPI",
		})

		paymentComp := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Component",
			"name":       "PaymentService",
		})

		// Port 1 attached to outerComp with type_id -> Interface and flags.
		port1 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Port",
			"name":       "payOut",
			"parent_id":  outerComp.ID,
			"component": map[string]any{
				"type_id":       paymentIface.ID,
				"is_service":    true,
				"is_behavior":   true,
				"is_conjugated": true,
				"multiplicity":  "1",
				"visibility":    "public",
			},
		})
		if port1.Component == nil || port1.Component.TypeID != paymentIface.ID || port1.Component.TypeName != "PaymentGatewayAPI" {
			t.Fatalf("expected Port1 typed by PaymentGatewayAPI, got %+v", port1.Component)
		}
		if port1.Component.IsService == nil || !*port1.Component.IsService ||
			port1.Component.IsBehavior == nil || !*port1.Component.IsBehavior ||
			port1.Component.IsConjugated == nil || !*port1.Component.IsConjugated {
			t.Fatalf("expected Port1 service/behavior/conjugated=true, got %+v", port1.Component)
		}
		createdPort1ID = port1.ID

		// Port 2 attached to paymentComp.
		port2 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Port",
			"name":       "payIn",
			"parent_id":  paymentComp.ID,
			"component": map[string]any{
				"type_id":    paymentIface.ID,
				"is_service": true,
			},
		})

		// Place shapes on ComponentDiagram with parent_diagram_element_id nesting.
		outerShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": outerComp.ID,
			"x":                40,
			"y":                40,
			"width":            280,
			"height":           180,
		})
		nestedShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          nestedComp.ID,
			"x":                         60,
			"y":                         90,
			"width":                     140,
			"height":                    70,
			"parent_diagram_element_id": outerShape.ID,
		})
		if nestedShape.ParentID != outerShape.ID {
			t.Errorf("expected nested Component shape parentId=%q, got %q", outerShape.ID, nestedShape.ParentID)
		}
		port1Shape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          port1.ID,
			"x":                         310,
			"y":                         110,
			"width":                     16,
			"height":                    16,
			"parent_diagram_element_id": outerShape.ID,
		})
		if port1Shape.ParentID != outerShape.ID {
			t.Errorf("expected Port1 shape parentId=%q, got %q", outerShape.ID, port1Shape.ParentID)
		}

		ifaceShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": paymentIface.ID,
			"x":                380,
			"y":                240,
			"width":            140,
			"height":           60,
		})
		_ = ifaceShape

		payCompShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": paymentComp.ID,
			"x":                480,
			"y":                40,
			"width":            200,
			"height":           140,
		})
		port2Shape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          port2.ID,
			"x":                         472,
			"y":                         110,
			"width":                     16,
			"height":                    16,
			"parent_diagram_element_id": payCompShape.ID,
		})
		_ = port2Shape

		// Realization (provided interface), Usage (required interface), and Connector (Port <-> Port).
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Realization",
			"from_id":           paymentComp.ID,
			"to_id":             paymentIface.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Usage",
			"from_id":           outerComp.ID,
			"to_id":             paymentIface.ID,
			"diagram_id":        diag.ID,
		})
		connRel := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Connector",
			"from_id":           port1.ID,
			"to_id":             port2.ID,
			"name":              "paymentChannel",
			"diagram_id":        diag.ID,
		})
		if connRel.ModelType != "Connector" || connRel.ConnectorID == "" {
			t.Fatalf("expected Connector relationship with visual connector, got %+v", connRel)
		}

		// Verify read via vp_get_diagram before clearing Port1 type_id.
		graphBeforeUpdate := callGetDiagram(t, ctx, session, diag.ID)
		foundTypedPort := false
		foundConnectorKind := false
		foundProvided := false
		foundRequired := false
		for _, n := range graphBeforeUpdate.Nodes {
			if n.ModelElementID == port1.ID && n.Component != nil && n.Component.TypeName == "PaymentGatewayAPI" {
				foundTypedPort = true
			}
		}
		for _, e := range graphBeforeUpdate.Edges {
			if e.Component != nil {
				switch e.Component.Kind {
				case "connector":
					foundConnectorKind = true
				case "provided_interface":
					foundProvided = true
				case "required_interface":
					foundRequired = true
				}
			}
		}
		if !foundTypedPort {
			t.Errorf("expected Port1 with typeName=PaymentGatewayAPI in ComponentDiagram nodes")
		}
		if !foundConnectorKind || !foundProvided || !foundRequired {
			t.Errorf("expected connector/provided_interface/required_interface edge summaries, got connector=%v provided=%v required=%v",
				foundConnectorKind, foundProvided, foundRequired)
		}

		// Update Port1 properties and clear type_id via "".
		updatedPort1 := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": port1.ID,
			"component": map[string]any{
				"type_id":       "",
				"is_service":    false,
				"is_behavior":   false,
				"is_conjugated": false,
				"multiplicity":  "0..*",
			},
		})
		if updatedPort1.Component == nil {
			t.Fatalf("expected component details on updated Port1")
		}
		if updatedPort1.Component.TypeID != "" || updatedPort1.Component.TypeName != "" {
			t.Errorf("expected Port1 type cleared, got typeId=%q typeName=%q",
				updatedPort1.Component.TypeID, updatedPort1.Component.TypeName)
		}
		if updatedPort1.Component.IsService == nil || *updatedPort1.Component.IsService {
			t.Errorf("expected Port1 isService=false after update, got %+v", updatedPort1.Component)
		}
		if updatedPort1.Component.Multiplicity != "0..*" {
			t.Errorf("expected Port1 multiplicity=0..*, got %q", updatedPort1.Component.Multiplicity)
		}

		// Verify read via vp_get_element.
		portRead := callGetElementFull(t, ctx, session, port1.ID)
		if portRead.Component == nil || portRead.Component.OwnerID != outerComp.ID || portRead.Component.TypeID != "" {
			t.Errorf("unexpected vp_get_element(Port1) component details: %+v", portRead.Component)
		}

		// Layout & PNG export.
		layoutRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_layout_diagram",
			Arguments: map[string]any{"diagram_id": diag.ID},
		})
		if err != nil || layoutRes.IsError {
			t.Fatalf("vp_layout_diagram(ComponentDiagram) failed: err=%v res=%v", err, layoutRes)
		}
		assertExportDiagramPngSucceeds(t, ctx, session, diag.ID)

		afterOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Errorf("expected zero new orphans after Component round-trip: before=%d after=%d orphans=%+v",
				beforeOrphans.OrphanCount, afterOrphans.OrphanCount, afterOrphans.Orphans)
		}
	})

	// 2. Deployment Diagram full round-trip + Manifestation vs plain Dependency vs Traceability.
	t.Run("deployment_diagram_round_trip", func(t *testing.T) {
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})

		diag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type":  "DeploymentDiagram",
			"name":          "E2E Prod Deployment Topology",
			"documentation": "Headless E2E Deployment Diagram",
		})
		if diag.Type != "DeploymentDiagram" {
			t.Fatalf("expected DeploymentDiagram type, got %q", diag.Type)
		}
		createdDepDiagID = diag.ID

		// Node (device, is_active: true) + nested Node (executionEnvironment) + Artifact + DeploymentSpecification.
		deviceNode := callCreateElement(t, ctx, session, map[string]any{
			"model_type":  "Node",
			"name":        "ProdK8sHost",
			"stereotypes": []string{"device"},
			"deployment": map[string]any{
				"is_active": true,
			},
		})
		if deviceNode.Deployment == nil || deviceNode.Deployment.IsActive == nil || !*deviceNode.Deployment.IsActive {
			t.Fatalf("expected device Node isActive=true, got %+v", deviceNode.Deployment)
		}
		createdDeviceNodeID = deviceNode.ID

		execEnvNode := callCreateElement(t, ctx, session, map[string]any{
			"model_type":  "Node",
			"name":        "JvmContainer",
			"parent_id":   deviceNode.ID,
			"stereotypes": []string{"executionEnvironment"},
		})

		artifact := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Artifact",
			"name":       "CheckoutArtifact",
			"deployment": map[string]any{
				"file_name": "checkout-1.0.jar",
			},
		})
		if artifact.Deployment == nil || artifact.Deployment.FileName != "checkout-1.0.jar" {
			t.Fatalf("expected Artifact fileName=checkout-1.0.jar, got %+v", artifact.Deployment)
		}

		depSpec := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "DeploymentSpecification",
			"name":       "CheckoutProdConfig",
			"parent_id":  artifact.ID,
			"deployment": map[string]any{
				"file_name":           "application-prod.yaml",
				"deployment_location": "/etc/checkout/application-prod.yaml",
				"execution_location":  "/opt/checkout/bin",
			},
		})
		if depSpec.Deployment == nil || depSpec.Deployment.DeploymentLocation != "/etc/checkout/application-prod.yaml" {
			t.Fatalf("expected DeploymentSpecification locations, got %+v", depSpec.Deployment)
		}
		createdDepSpecID = depSpec.ID

		// Place on DeploymentDiagram with parent_diagram_element_id nesting.
		deviceShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": deviceNode.ID,
			"x":                40,
			"y":                40,
			"width":            360,
			"height":           240,
		})
		execEnvShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          execEnvNode.ID,
			"x":                         60,
			"y":                         90,
			"width":                     280,
			"height":                    160,
			"parent_diagram_element_id": deviceShape.ID,
		})
		if execEnvShape.ParentID != deviceShape.ID {
			t.Errorf("expected nested Node shape parentId=%q, got %q", deviceShape.ID, execEnvShape.ParentID)
		}

		artShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": artifact.ID,
			"x":                460,
			"y":                60,
			"width":            200,
			"height":           130,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          depSpec.ID,
			"x":                         480,
			"y":                         110,
			"width":                     160,
			"height":                    60,
			"parent_diagram_element_id": artShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": createdOuterCompID,
			"x":                460,
			"y":                250,
			"width":            180,
			"height":           80,
		})

		// Deployment (Node -> Artifact; VP 18.1 requires Node as from and Artifact as to), Manifestation (Artifact -> Component), and plain Dependency (Artifact -> Component).
		revDepRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Deployment",
				"from_id":           artifact.ID,
				"to_id":             execEnvNode.ID,
			},
		})
		if err != nil {
			t.Fatalf("transport error probing reverse Deployment: %v", err)
		}
		if !revDepRes.IsError || !strings.Contains(extractToolText(t, revDepRes), "409") {
			t.Errorf("expected VP 18.1 to reject Deployment(Artifact -> Node) with 409, got isError=%v text=%s",
				revDepRes.IsError, extractToolText(t, revDepRes))
		}

		depRel := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Deployment",
			"from_id":           execEnvNode.ID,
			"to_id":             artifact.ID,
			"name":              "deploysTo",
			"diagram_id":        diag.ID,
		})
		if depRel.ModelType != "Deployment" || depRel.ConnectorID == "" {
			t.Fatalf("expected Deployment relationship with connector, got %+v", depRel)
		}

		manRel := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Manifestation",
			"from_id":           artifact.ID,
			"to_id":             createdOuterCompID,
			"name":              "manifestsCheckout",
			"diagram_id":        diag.ID,
		})
		if manRel.Deployment == nil || manRel.Deployment.IsManifestation == nil || !*manRel.Deployment.IsManifestation {
			t.Fatalf("expected Manifestation deployment.isManifestation=true, got %+v", manRel)
		}
		createdManifestID = manRel.ID

		plainDepRel := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Dependency",
			"from_id":           artifact.ID,
			"to_id":             createdOuterCompID,
			"name":              "plainDep",
			"diagram_id":        diag.ID,
		})
		if plainDepRel.Deployment != nil {
			t.Errorf("expected plain Dependency to have nil deployment projection, got %+v", plainDepRel.Deployment)
		}

		// Verify plain Dependency has no deployment projection via vp_get_element, while Manifestation does.
		plainDepRaw := callGetElementRaw(t, ctx, session, plainDepRel.ID)
		if strings.Contains(plainDepRaw, `"deployment"`) {
			t.Errorf("plain Dependency leaked deployment field: %s", plainDepRaw)
		}
		manElem := callGetElementFull(t, ctx, session, manRel.ID)
		if manElem.Deployment == nil || manElem.Deployment.IsManifestation == nil || !*manElem.Deployment.IsManifestation {
			t.Errorf("expected Manifestation element deployment.isManifestation=true, got %+v", manElem.Deployment)
		}

		// Verify vp_get_traceability does NOT confuse <<manifest>> with <<trace>>.
		traceRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_traceability",
			Arguments: map[string]any{
				"element_id": artifact.ID,
				"direction":  "both",
				"max_depth":  2,
			},
		})
		if err != nil || traceRes.IsError {
			t.Fatalf("vp_get_traceability failed: err=%v res=%v", err, traceRes)
		}
		var traceGraph vpclient.TraceabilityGraph
		if err := json.Unmarshal([]byte(extractToolText(t, traceRes)), &traceGraph); err != nil {
			t.Fatalf("unmarshal traceability graph: %v", err)
		}
		if len(traceGraph.Links) != 0 {
			t.Errorf("expected <<manifest>> not to appear as traceability link, got %+v", traceGraph.Links)
		}

		// Update Artifact and DeploymentSpecification.
		updArt := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": artifact.ID,
			"deployment": map[string]any{
				"file_name": "checkout-2.0.jar",
			},
		})
		if updArt.Deployment == nil || updArt.Deployment.FileName != "checkout-2.0.jar" {
			t.Errorf("expected updated Artifact fileName=checkout-2.0.jar, got %+v", updArt.Deployment)
		}

		updSpec := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": depSpec.ID,
			"deployment": map[string]any{
				"file_name":           "application-v2.yaml",
				"deployment_location": "/etc/checkout/v2",
				"execution_location":  "/opt/checkout/v2",
			},
		})
		if updSpec.Deployment == nil || updSpec.Deployment.FileName != "application-v2.yaml" ||
			updSpec.Deployment.DeploymentLocation != "/etc/checkout/v2" ||
			updSpec.Deployment.ExecutionLocation != "/opt/checkout/v2" {
			t.Errorf("unexpected updated DeploymentSpecification: %+v", updSpec.Deployment)
		}

		// Verify vp_get_diagram summaries on DeploymentDiagram.
		depGraph := callGetDiagram(t, ctx, session, diag.ID)
		foundActiveNode := false
		foundManifestEdge := false
		for _, n := range depGraph.Nodes {
			if n.ModelElementID == deviceNode.ID && n.Deployment != nil && n.Deployment.IsActive != nil && *n.Deployment.IsActive {
				foundActiveNode = true
			}
		}
		for _, e := range depGraph.Edges {
			if e.ModelElementID == manRel.ID {
				if e.Deployment == nil || e.Deployment.IsManifestation == nil || !*e.Deployment.IsManifestation {
					t.Errorf("expected manifestation edge summary on DeploymentDiagram, got %+v", e.Deployment)
				}
				foundManifestEdge = true
			}
			if e.ModelElementID == plainDepRel.ID && e.Deployment != nil {
				t.Errorf("expected plain Dependency edge on DeploymentDiagram to have nil deployment summary, got %+v", e.Deployment)
			}
		}
		if !foundActiveNode || !foundManifestEdge {
			t.Errorf("missing expected DeploymentDiagram summaries: activeNode=%v manifestEdge=%v", foundActiveNode, foundManifestEdge)
		}

		assertExportDiagramPngSucceeds(t, ctx, session, diag.ID)

		afterOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Errorf("expected zero new orphans after Deployment round-trip: before=%d after=%d orphans=%+v",
				beforeOrphans.OrphanCount, afterOrphans.OrphanCount, afterOrphans.Orphans)
		}
	})

	// 3. vp_batch_mutate: dry_run, full $ref build, and forced mid-batch failure rollback.
	t.Run("batch_mutate_dry_run_execute_and_rollback", func(t *testing.T) {
		if testEnv.mode == "headless" {
			saveRes := callSaveProject(t, ctx, session)
			if !saveRes.Saved || saveRes.Dirty {
				t.Fatalf("expected clean save before dry_run test, got %+v", saveRes)
			}
		}

		beforeDry := callGetProjectInfo(t, ctx, session)

		batchOps := []map[string]any{
			{
				"op":    "create_diagram",
				"alias": "b_comp_d",
				"params": map[string]any{
					"diagram_type": "ComponentDiagram",
					"name":         "Batch Component View",
				},
			},
			{
				"op":    "create_diagram",
				"alias": "b_dep_d",
				"params": map[string]any{
					"diagram_type": "DeploymentDiagram",
					"name":         "Batch Deployment View",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_iface",
				"params": map[string]any{
					"model_type": "Interface",
					"name":       "BatchAPI",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_c1",
				"params": map[string]any{
					"model_type": "Component",
					"name":       "BatchOrders",
					"component": map[string]any{
						"indirectly_instantiated": true,
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_p1",
				"params": map[string]any{
					"model_type": "Port",
					"name":       "outPort",
					"parent_id":  "$ref:b_c1",
					"component": map[string]any{
						"type_id":    "$ref:b_iface",
						"is_service": true,
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_c2",
				"params": map[string]any{
					"model_type": "Component",
					"name":       "BatchBilling",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_p2",
				"params": map[string]any{
					"model_type": "Port",
					"name":       "inPort",
					"parent_id":  "$ref:b_c2",
					"component": map[string]any{
						"type_id": "$ref:b_iface",
					},
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_c1_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_comp_d",
					"model_element_id": "$ref:b_c1",
					"x":                40,
					"y":                40,
					"width":            180,
					"height":           100,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_p1_sh",
				"params": map[string]any{
					"diagram_id":                "$ref:b_comp_d",
					"model_element_id":          "$ref:b_p1",
					"x":                         212,
					"y":                         80,
					"width":                     16,
					"height":                    16,
					"parent_diagram_element_id": "$ref:b_c1_sh",
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_c2_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_comp_d",
					"model_element_id": "$ref:b_c2",
					"x":                340,
					"y":                40,
					"width":            180,
					"height":           100,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_p2_sh",
				"params": map[string]any{
					"diagram_id":                "$ref:b_comp_d",
					"model_element_id":          "$ref:b_p2",
					"x":                         332,
					"y":                         80,
					"width":                     16,
					"height":                    16,
					"parent_diagram_element_id": "$ref:b_c2_sh",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_conn",
				"params": map[string]any{
					"relationship_type": "Connector",
					"from_id":           "$ref:b_p1",
					"to_id":             "$ref:b_p2",
					"diagram_id":        "$ref:b_comp_d",
					"from_shape_id":     "$ref:b_p1_sh",
					"to_shape_id":       "$ref:b_p2_sh",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_node",
				"params": map[string]any{
					"model_type":  "Node",
					"name":        "BatchHost",
					"stereotypes": []string{"device"},
					"deployment": map[string]any{
						"is_active": true,
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_art",
				"params": map[string]any{
					"model_type": "Artifact",
					"name":       "BatchOrdersJar",
					"deployment": map[string]any{
						"file_name": "batch-orders.jar",
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_spec",
				"params": map[string]any{
					"model_type": "DeploymentSpecification",
					"name":       "BatchSpec",
					"parent_id":  "$ref:b_art",
					"deployment": map[string]any{
						"file_name":           "batch.yml",
						"deployment_location": "/etc/batch",
						"execution_location":  "/opt/batch",
					},
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_node_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_dep_d",
					"model_element_id": "$ref:b_node",
					"x":                40,
					"y":                40,
					"width":            200,
					"height":           140,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_art_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_dep_d",
					"model_element_id": "$ref:b_art",
					"x":                320,
					"y":                40,
					"width":            180,
					"height":           100,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_c1_dep_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_dep_d",
					"model_element_id": "$ref:b_c1",
					"x":                320,
					"y":                200,
					"width":            180,
					"height":           80,
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_deploy",
				"params": map[string]any{
					"relationship_type": "Deployment",
					"from_id":           "$ref:b_node",
					"to_id":             "$ref:b_art",
					"diagram_id":        "$ref:b_dep_d",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_manifest",
				"params": map[string]any{
					"relationship_type": "Manifestation",
					"from_id":           "$ref:b_art",
					"to_id":             "$ref:b_c1",
					"diagram_id":        "$ref:b_dep_d",
				},
			},
		}

		// 3a: dry_run=true leaves project clean (isModified == false).
		dryRes := callBatchMutate(t, ctx, session, map[string]any{
			"dry_run":    true,
			"operations": batchOps,
		})
		if !dryRes.DryRun || !dryRes.Validated || dryRes.ExecutedCount != 0 {
			t.Fatalf("unexpected dry_run result: %+v", dryRes)
		}
		afterDry := callGetProjectInfo(t, ctx, session)
		if afterDry.DiagramCount != beforeDry.DiagramCount || afterDry.ModelElementCount != beforeDry.ModelElementCount {
			t.Fatalf("dry_run mutated project counts: before=%+v after=%+v", beforeDry, afterDry)
		}
		if testEnv.mode == "headless" && afterDry.Dirty {
			t.Errorf("expected isModified == false after dry_run, got Dirty=true")
		}

		// 3b: execute batch.
		batchRes := callBatchMutate(t, ctx, session, map[string]any{
			"operations": batchOps,
		})
		if batchRes.ExecutedCount != len(batchOps) {
			t.Fatalf("expected %d executed steps, got %d", len(batchOps), batchRes.ExecutedCount)
		}
		batchPort := callGetElementFull(t, ctx, session, batchRes.Aliases["b_p1"])
		if batchPort.Component == nil || batchPort.Component.TypeID != batchRes.Aliases["b_iface"] {
			t.Errorf("expected batch Port typeId resolved via $ref, got %+v", batchPort.Component)
		}

		// 3c: forced mid-batch failure triggers full reverse-order rollback with zero leaked diagrams/ConnectorEnds/Ports/DeploymentSpecs.
		beforeRollbackInfo := callGetProjectInfo(t, ctx, session)
		beforeRollbackOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		beforeRollbackPorts := callSearchElements(t, ctx, session, map[string]any{"model_type": "Port"}).Total
		beforeRollbackSpecs := callSearchElements(t, ctx, session, map[string]any{"model_type": "DeploymentSpecification"}).Total
		beforeRollbackConnEnds := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConnectorEnd"}).Total

		failRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "rb_d",
						"params": map[string]any{
							"diagram_type": "ComponentDiagram",
							"name":         "RollbackCompDiagram",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_c1",
						"params": map[string]any{
							"model_type": "Component",
							"name":       "RollbackComp1",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_p1",
						"params": map[string]any{
							"model_type": "Port",
							"name":       "rbPort1",
							"parent_id":  "$ref:rb_c1",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_p2",
						"params": map[string]any{
							"model_type": "Port",
							"name":       "rbPort2",
							"parent_id":  "$ref:rb_c1",
						},
					},
					{
						"op":    "create_relationship",
						"alias": "rb_conn",
						"params": map[string]any{
							"relationship_type": "Connector",
							"from_id":           "$ref:rb_p1",
							"to_id":             "$ref:rb_p2",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_node",
						"params": map[string]any{
							"model_type": "Node",
							"name":       "RollbackNode",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_art",
						"params": map[string]any{
							"model_type": "Artifact",
							"name":       "RollbackArtifact",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_spec",
						"params": map[string]any{
							"model_type": "DeploymentSpecification",
							"name":       "RollbackSpec",
							"parent_id":  "$ref:rb_art",
						},
					},
					{
						"op":    "create_relationship",
						"alias": "rb_deploy",
						"params": map[string]any{
							"relationship_type": "Deployment",
							"from_id":           "$ref:rb_node",
							"to_id":             "$ref:rb_art",
						},
					},
					{
						"op":    "create_relationship",
						"alias": "rb_manifest",
						"params": map[string]any{
							"relationship_type": "Manifestation",
							"from_id":           "$ref:rb_art",
							"to_id":             "$ref:rb_c1",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_c1_v1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_d",
							"model_element_id": "$ref:rb_c1",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_c1_v2",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_d",
							"model_element_id": "$ref:rb_c1",
						},
					},
					{
						// Deterministic Phase 2 409 Conflict: rb_c1 has 2 shapes on rb_d and from_shape_id is omitted.
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Dependency",
							"from_id":           "$ref:rb_c1",
							"to_id":             "$ref:rb_c1",
							"diagram_id":        "$ref:rb_d",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("CallTool transport error: %v", err)
		}
		failText := extractToolText(t, failRes)
		if !failRes.IsError || !strings.Contains(failText, "409") || !strings.Contains(failText, "rolled_back=true") {
			t.Fatalf("expected 409 with rolled_back=true, got isError=%v text=%s", failRes.IsError, failText)
		}

		afterRollbackInfo := callGetProjectInfo(t, ctx, session)
		if afterRollbackInfo.DiagramCount != beforeRollbackInfo.DiagramCount {
			t.Errorf("diagram count changed after rollback: before=%d after=%d", beforeRollbackInfo.DiagramCount, afterRollbackInfo.DiagramCount)
		}
		if callSearchElements(t, ctx, session, map[string]any{"q": "RollbackComp1"}).Total != 0 {
			t.Errorf("expected RollbackComp1 to be deleted after rollback")
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "Port"}).Total; got != beforeRollbackPorts {
			t.Errorf("Port count leaked after rollback: before=%d after=%d", beforeRollbackPorts, got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "DeploymentSpecification"}).Total; got != beforeRollbackSpecs {
			t.Errorf("DeploymentSpecification count leaked after rollback: before=%d after=%d", beforeRollbackSpecs, got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConnectorEnd"}).Total; got != beforeRollbackConnEnds {
			t.Errorf("ConnectorEnd count leaked after rollback: before=%d after=%d", beforeRollbackConnEnds, got)
		}
		afterRollbackOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterRollbackOrphans.OrphanCount != beforeRollbackOrphans.OrphanCount {
			t.Errorf("orphan count changed after rollback: before=%d after=%d orphans=%+v",
				beforeRollbackOrphans.OrphanCount, afterRollbackOrphans.OrphanCount, afterRollbackOrphans.Orphans)
		}
	})

	// 4. Zero-noise isolation on Class, BPMN, Activity, and State Machine diagrams/elements + --read-only verification.
	t.Run("zero_noise_isolation_and_read_only_mode", func(t *testing.T) {
		diagrams := callListDiagrams(t, ctx, session)
		checkedClass := false
		for _, d := range diagrams {
			if d.Type == "ClassDiagram" || d.Type == "BusinessProcessDiagram" || d.Type == "ActivityDiagram" || d.Type == "StateDiagram" {
				rawRes, err := session.CallTool(ctx, &mcp.CallToolParams{
					Name:      "vp_get_diagram",
					Arguments: map[string]any{"diagram_id": d.ID},
				})
				if err != nil || rawRes.IsError {
					t.Fatalf("vp_get_diagram(%s) failed: err=%v res=%v", d.ID, err, rawRes)
				}
				rawJSON := extractToolText(t, rawRes)
				if strings.Contains(rawJSON, `"component"`) || strings.Contains(rawJSON, `"deployment"`) {
					t.Errorf("unexpected component/deployment noise on %s diagram %s: %s", d.Type, d.ID, rawJSON)
				}
				graph := callGetDiagram(t, ctx, session, d.ID)
				if len(graph.Nodes) > 0 && graph.Nodes[0].ModelElementID != "" {
					elemRaw := callGetElementRaw(t, ctx, session, graph.Nodes[0].ModelElementID)
					if strings.Contains(elemRaw, `"component"`) || strings.Contains(elemRaw, `"deployment"`) {
						t.Errorf("unexpected component/deployment noise on %s element %s: %s",
							d.Type, graph.Nodes[0].ModelElementID, elemRaw)
					}
				}
				if d.Type == "ClassDiagram" {
					checkedClass = true
				}
			}
		}
		if !checkedClass {
			t.Errorf("expected at least one ClassDiagram in fixture to verify zero-noise isolation")
		}

		// Verify --read-only exposes 13 tools and returns component & deployment read fields cleanly.
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		if len(listRes.Tools) != 13 {
			t.Fatalf("expected 13 read-only tools, got %d", len(listRes.Tools))
		}

		roCompGraph := callGetDiagram(t, ctx, roSession, createdCompDiagID)
		if len(roCompGraph.Nodes) == 0 {
			t.Fatalf("expected nodes in ComponentDiagram in --read-only mode")
		}
		roPortElem := callGetElementFull(t, ctx, roSession, createdPort1ID)
		if roPortElem.Component == nil || roPortElem.Component.OwnerID != createdOuterCompID {
			t.Errorf("expected Port component.ownerId in --read-only mode, got %+v", roPortElem.Component)
		}

		roDepGraph := callGetDiagram(t, ctx, roSession, createdDepDiagID)
		if len(roDepGraph.Nodes) == 0 {
			t.Fatalf("expected nodes in DeploymentDiagram in --read-only mode")
		}
		roNodeElem := callGetElementFull(t, ctx, roSession, createdDeviceNodeID)
		if roNodeElem.Deployment == nil || roNodeElem.Deployment.IsActive == nil || !*roNodeElem.Deployment.IsActive {
			t.Errorf("expected Node deployment.isActive in --read-only mode, got %+v", roNodeElem.Deployment)
		}
		roSpecElem := callGetElementFull(t, ctx, roSession, createdDepSpecID)
		if roSpecElem.Deployment == nil || roSpecElem.Deployment.DeploymentLocation != "/etc/checkout/v2" {
			t.Errorf("expected DeploymentSpecification deployment details in --read-only mode, got %+v", roSpecElem.Deployment)
		}
		roManElem := callGetElementFull(t, ctx, roSession, createdManifestID)
		if roManElem.Deployment == nil || roManElem.Deployment.IsManifestation == nil || !*roManElem.Deployment.IsManifestation {
			t.Errorf("expected Manifestation deployment.isManifestation in --read-only mode, got %+v", roManElem.Deployment)
		}
	})
}
